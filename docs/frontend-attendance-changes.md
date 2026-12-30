# 출석 API 변경사항 (프론트 전달용)

- 기존 API 경로와 응답 필드는 그대로입니다. 아래 내용은 모두 **추가**이고, 예외는 맨 아래 "동작이 바뀐 것"입니다.
- 백엔드는 2026-12-30에 운영(`https://pw3.porogramr.com`) 배포가 끝났습니다. 바로 적용하시면 됩니다.
- 장기 미출석·연속 출석 표시와 대시보드 통계 API는 [별도 문서](frontend-long-term-absence.md)에 있습니다.

## 일정: 2027-01-03(일) 전까지

| 순서 | 할 일 | 담당 |
|---|---|---|
| 1 | 등록일 기준 명단(1번), 실시간 갱신 수정(2번) 배포 | 프론트 |
| 2 | 2027학년도 반 배정 | **완료** (2026-12-30) |
| 3 | 학년도 `2026` 고정값 제거(3번) 배포 | 프론트 |

- 2027학년도 반 배정이 끝났으므로 1과 3을 함께 배포하셔도 됩니다. 새 중1 반과 담임은 아직 배정 전입니다.
- 1월 3일 21시에 Acts29 자동 동기화가 2027학년도 반의 출석을 읽습니다. 그때까지 3이 배포되지 않으면 화면에서 체크한 출석이 2026학년도 반에 저장돼서 **Acts29에 반영되지 않습니다.**

## 1. 필수: 등록 전 학생이 과거 날짜에 보이는 문제

명단 API에 선택 파라미터 `date`(yyyy-MM-dd)가 생겼습니다. 응답 형식은 같습니다.

```
GET /api/student-classes/school-year/{schoolYear}?date=2026-03-05
GET /api/student-classes/classroom/{classRoomId}?schoolYear=2026&date=2026-03-05
GET /api/student-classes/class/{classRoomId}/year/{schoolYear}?date=2026-03-05
```

- `date`가 있으면 그날까지 등록한 학생과 그날 출석 기록이 있는 학생만 옵니다.
- `date`가 없으면 지금처럼 전체 명단이 옵니다. 반 배정이나 학생 관리 화면은 그대로 두면 됩니다.
- 그날 학생이 없는 반은 `students: []`로 옵니다.

수정할 곳:

| 파일 | 변경 |
|---|---|
| `app/(shared)/(api)/student.ts` `getStudentClassesByYear` | `date?: string` 인자를 받아 쿼리로 전달 |
| `app/(shared)/(hooks)/useStudentAttendance.ts:73` | `getStudentClassesByYear(2026, date)` (`2026`은 3번에서 제거) |
| `parent-attendance/components/ParentsAttendance.tsx:49` | `getStudentClassesByYear(2026, sunday)` (`2026`은 3번에서 제거) |

```ts
export const getStudentClassesByYear = async (schoolYear: number, date?: string): Promise<StudentClassItem[]> => {
  const response = await axios.get(
    `${process.env.API_URL}/student-classes/school-year/${schoolYear}`,
    { params: { date } }
  );
  return response.data;
};
```

## 2. 필수: 실시간 출석 갱신

### 2-1. 접속 주소 변경

`useAttendanceWebSocket.ts:32`에 고정된 `api.pw3hub.xyz`가 응답하지 않습니다(2026-12-30 확인). 운영 서버 주소로 바꿔 주세요.

```ts
// 변경 전
new SockJS("https://api.pw3hub.xyz/ws-attendance")
// 변경 후
new SockJS("https://pw3.porogramr.com/ws-attendance")
```

배포 환경변수 `API_URL`도 `pw3.porogramr.com`을 보고 있는지 함께 확인해 주세요.

### 2-2. 다른 날짜의 출석이 현재 화면에 표시되는 문제

`/topic/attendance` 메시지에 `date`와 `studentId`가 추가됐습니다. `id`의 의미는 그대로입니다(학생은 studentClassId, 교사는 teacherId).

```json
{
  "type": "STUDENT",
  "id": 321,
  "name": "홍길동",
  "status": "ATTEND",
  "timestamp": "2026-03-08T09:01:02.000",
  "studentId": 45,
  "date": "2026-03-08"
}
```

- `date`는 저장한 시각이 아니라 **출석 대상 날짜**입니다. 교사 메시지의 `studentId`는 `null`입니다.
- `useAttendanceWebSocket.ts`에서 메시지를 파싱한 직후, 교사 분기보다 **앞에** 추가해 주세요.

```ts
if (data.date !== date) return;
```

## 3. 필수(2027-01-03 전): 학년도 `2026` 고정값 제거

학년도는 **1월에 시작**합니다. `2027`로 바꾸지 말고 조회 날짜의 연도를 학년도로 써 주세요. 그래야 2026년 날짜를 조회하면 2026학년도 반이, 2027년 날짜를 조회하면 2027학년도 반이 나옵니다.

```ts
const schoolYear = Number(date.slice(0, 4));
```

고칠 곳:

| 파일 | 현재 |
|---|---|
| `app/(shared)/(hooks)/useStudentAttendance.ts:73` | `getStudentClassesByYear(2026)` |
| `app/(shared)/(hooks)/useStudentAttendance.ts:74` | `getStudentAttendances(2026, date)` |
| `app/(app)/management/components/AttendanceManagement.tsx:139` | `getStudentAttendances(2026, selectedDate)` |
| `app/(app)/parent-attendance/components/ParentsAttendance.tsx:49` | `getStudentClassesByYear(2026)` |
| `app/(app)/attendance/components/ParentsAttendance.tsx:32` | `getStudentClassesByYear(2026)` |

## 4. 권장: studentId로 출석 체크

```
PUT /api/attendances/students/{studentId}/{date}?schoolYear={schoolYear}
{ "status": "ATTEND" }        // ATTEND | LATE | ABSENT | OTHER

GET /api/attendances/students/{studentId}
```

- PUT은 새로 만들면 `201`, 수정하면 `200`이고 본문은 없습니다. `schoolYear`는 필수입니다.
- 해당 학년도에 배정된 반이 없으면 `404`, `code: "STUDENT_CLASS_NOT_FOUND"`입니다.
- GET은 학년도와 관계없이 그 학생의 전체 출석을 날짜순으로 줍니다.
- 기존 `PUT /api/attendances/{studentClassId}/{date}`도 계속 동작합니다.
- **기존 경로에 studentId를 넣으면 안 됩니다.** 둘 다 숫자라 에러 없이 다른 학생의 출석이 저장될 수 있습니다.

`GET /api/attendances/classes/year/{schoolYear}/date/{date}`의 학생 항목에도 `studentId`가 추가됐습니다.

옮길 때 바꿀 곳: `attendance.ts:63`, `useStudentAttendance.ts`(42~59, 85, 129), `AttendanceManagement.tsx:150`, `useAttendanceWebSocket.ts:55`

## 5. 선택: 등록일과 반 변경

**등록일** — 학생 응답에 `registeredAt`("yyyy-MM-dd")이 추가됐고, `POST /api/students`와 `PUT /api/students/{id}` 요청에도 넣을 수 있습니다.

- 등록할 때 생략하면 오늘 날짜가 들어갑니다.
- 수정할 때 생략하면 기존 값이 유지됩니다.

**반 변경**

```
PUT /api/student-classes
{ "studentId": 45, "classRoomId": 7, "schoolYear": 2026 }
```

studentClassId와 출석 기록은 유지됩니다. 과거 날짜를 조회해도 **새 반**의 학생으로 나옵니다.

## 동작이 바뀐 것

- `POST /api/student-classes`: 같은 학년도에 이미 반이 있는 학생이면 `409`, `code: "STUDENT_ALREADY_ASSIGNED"`를 줍니다. 전에는 중복 배정됐습니다. 응답의 `message`를 화면에 보여주면 됩니다.
- 날짜별 출석 조회 API: 등록 전 학생이 빠집니다.
- 1~2월 날짜의 반별 출석 조회와 반별 일요일 요약: 전년도가 아니라 그해 학년도의 반을 조회합니다.
- 일요일 요약, 학년별 통계, 월간 반별 리포트: 전체 인원이 날짜별 명단 기준이라 과거 출석률이 전보다 높아질 수 있습니다.

## 따로 확인이 필요한 것

- `SelfAttendance.tsx`는 이름으로 학생을 찾아서, 동명이인이면 다른 학생이 출석 처리될 수 있습니다.
