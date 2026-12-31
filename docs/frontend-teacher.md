# 교사 명단과 휴직 기능 (프론트 전달용)

- 백엔드는 2026-12-30에 운영(`https://pw3.porogramr.com`) 배포가 끝났습니다.
- [출석 API 변경사항](frontend-attendance-changes.md) 1~3번과 [장기 미출석 문서](frontend-long-term-absence.md)를 먼저 적용해 주세요. 이 문서는 그다음입니다.
- 적용 전에도 화면은 깨지지 않습니다. 출석 화면의 교사 명단이 지금처럼 현재 교사 전체로 보일 뿐입니다.

| 순서 | 할 일 | 화면 |
|---|---|---|
| 1 | 교사 목록을 날짜 기준으로 조회 | 출석부, 출석 페이지 |
| 2 | 휴직·복귀 기능 추가 | 교사 관리 |
| 3 | (선택) 등록일 입력 | 교사 등록·수정 |

## 날짜별 교사 명단의 기준

지금은 12월에 등록한 교사가 3월 출석부에도 "미체크"로 나오고, 그만둔 교사는 실제로 봉사한 날짜에서도 사라집니다. 이제 백엔드가 날짜별 명단을 줍니다.

| 교사 | 명단과 출석률에 나오는 날짜 |
|---|---|
| 새로 등록한 교사 | 등록일부터 |
| 삭제된 교사 | 삭제일 전날까지 |
| 휴직한 교사 | 휴직 시작일 전날까지, 그리고 복귀일부터 |
| 위와 관계없이 그날 출석·지각한 교사 | 그날은 항상 나옴 (휴가 나와 출석한 날 등) |

아래 API는 이미 이 기준으로 나오므로 프론트에서 바꿀 것이 없습니다.

- `/api/attendance/teachers/status?date=`
- `/api/attendances/summary-by-date`
- `/api/attendances/summary/daily`의 `teachers`

## 1. 교사 목록을 날짜 기준으로 조회

```
GET /api/teacher?date=2026-12-27   그 날짜의 명단 (이후 삭제된 교사 포함) → 출석 화면
GET /api/teacher                   현재 교사 전체 (휴직 중인 교사 포함)    → 관리 화면
```

응답의 기존 필드는 그대로이고 `registeredAt`과 `currentLeave`가 추가됐습니다. 이후 삭제된 교사는 `deletedAt`에 값이 있습니다.

```json
{
  "id": 12,
  "name": "홍길동",
  "deletedAt": null,
  "registeredAt": "2025-01-01",
  "currentLeave": {
    "id": 3,
    "startDate": "2027-02-01",
    "returnDate": null,
    "reason": "MILITARY",
    "memo": "2028년 8월 전역 예정"
  }
}
```

`currentLeave`는 조회한 날짜(없으면 오늘)에 휴직 중일 때만 값이 있고, 아니면 `null`입니다.

```ts
export type LeaveReason = "MILITARY" | "STUDY_ABROAD" | "OTHER"; // 입대 | 유학 | 기타

export interface TeacherLeave {
  id: number;
  startDate: string;          // yyyy-MM-dd
  returnDate: string | null;  // 다시 나오는 첫날. null이면 복귀 미정
  reason: LeaveReason;
  memo: string | null;
}

// 교사 타입에 추가
registeredAt: string;         // yyyy-MM-dd
currentLeave: TeacherLeave | null;
```

### 수정할 곳

```ts
// app/(shared)/(api)/teacher.ts
export const getTeacherList = async (date?: string) => {
  const response = await axios.get(`${process.env.API_URL}/teacher`, { params: { date } });
  return response.data;
};

// app/(shared)/(api)/queryKeys.ts
teachersList: (date?: string) => (date ? ["teachers-list", date] as const : ["teachers-list"] as const),
```

**주의:** 지금은 `queryFn: getTeacherList`로 함수를 그대로 넘기는 곳이 많습니다. 그대로 두면 React Query가 첫 번째 인자로 넘기는 객체가 `date`로 들어가서 요청이 실패합니다. **모두 화살표 함수로 바꿔 주세요.**

| 파일 | 변경 |
|---|---|
| `app/(app)/management/components/AttendanceRoster.tsx:79` | `teachersList(selectedDate)`, `() => getTeacherList(selectedDate)` |
| `components/attendance/LiveAttendance.tsx:30` | `teachersList(date)`, `() => getTeacherList(date)` |
| `app/(app)/management/components/TeacherManagement.tsx:41` | `() => getTeacherList()` (전체) |
| `app/(app)/management/components/FindClassList.tsx:58` | `() => getTeacherList()` (전체) |
| `app/(app)/dashboard/components/TeacherAttendanceSummaryCard.tsx:15` | `/attendances/summary/daily`로 바꾸면 필요 없어짐. 그전까지는 `() => getTeacherList()` |

**삭제된 교사는 체크를 막아 주세요.** `deletedAt`이 있는 교사는 과거 기록을 보여주기만 하고 출석 버튼은 비활성화합니다. 출석 저장 API가 삭제된 교사를 받지 않아 오류가 납니다.

## 2. 휴직·복귀 기능

입대, 유학 등으로 잠시 떠난 교사를 삭제하지 않고 **휴직 기간**으로 관리합니다. 기존 출석 기록과 담임 반은 그대로 남습니다. 다른 교사를 담임으로 배정하려면 기존 반 배정 화면을 쓰면 됩니다.

### API

| 메서드 | 주소 | 설명 | 성공 |
|---|---|---|---|
| `GET` | `/api/teacher/{teacherId}/leaves` | 휴직 기록 전체 (최근 순, 예정 포함) | `200` |
| `POST` | `/api/teacher/{teacherId}/leaves` | 휴직 등록 | `201` |
| `PUT` | `/api/teacher/{teacherId}/leaves/{leaveId}` | 수정, 복귀 처리 | `200` |
| `DELETE` | `/api/teacher/{teacherId}/leaves/{leaveId}` | 잘못 등록한 기록 삭제 | `204` (본문 없음) |

등록과 수정의 요청 본문은 같습니다. `startDate`와 `reason`은 필수입니다.

```json
{ "startDate": "2027-02-01", "returnDate": null, "reason": "MILITARY", "memo": "2028년 8월 전역 예정" }
```

- **복귀 처리**는 `PUT`으로 `returnDate`를 넣는 것입니다. `PUT`은 전체를 덮어쓰므로 **기존 `startDate`, `reason`, `memo`도 함께 보내 주세요.** `memo`를 빼면 지워집니다.
- 복귀할 때 `DELETE`를 쓰면 안 됩니다. 쉬던 기간이 모두 미체크로 잡힙니다.
- 시작일은 과거나 미래 모두 됩니다. 과거로 넣으면 그 기간의 명단과 통계에도 소급 적용됩니다.

오류가 나면 응답의 `message`를 그대로 보여주면 됩니다.

| 상태 | `code` | 경우 |
|---|---|---|
| `400` | `VALIDATION_FAILED` | 시작일이나 사유 누락. 항목별 메시지도 함께 옵니다 |
| `400` | `INVALID_LEAVE_PERIOD` | 복귀일이 시작일과 같거나 앞섬 |
| `404` | `TEACHER_NOT_FOUND`, `TEACHER_LEAVE_NOT_FOUND` | 없는 교사 또는 기록 |
| `409` | `TEACHER_LEAVE_OVERLAPPED` | 기존 휴직 기간과 겹침 |

### 화면 제안

**교사 목록** (`TeacherManagement.tsx`) — `currentLeave`가 있으면 이름 옆에 `휴직 중 · 입대` 배지를 붙입니다. `returnDate`가 있으면 `휴직 중 · 유학 (3/7 복귀)`처럼 보여줍니다.

**교사 상세** (`NewPeople.tsx`, 수정 모드이고 `type === "teacher"`일 때)

- 휴직 중이 아니면 `휴직 처리` 버튼: 시작일(기본 오늘), 사유, 복귀 예정일(선택), 메모 입력
- 휴직 중이면 `복귀 처리` 버튼: 복귀일(기본 오늘) 입력
- 아직 시작하지 않은 휴직은 `currentLeave`에 나오지 않습니다. 예정된 휴직까지 보여주려면 `GET .../leaves`를 쓰세요.
- 삭제 버튼 근처에 `잠시 쉬는 선생님은 삭제 대신 휴직 처리를 이용해 주세요` 안내를 권장합니다.

### 저장 후 갱신

```ts
queryClient.invalidateQueries({ queryKey: queryKeys.teachers() });
queryClient.invalidateQueries({ queryKey: queryKeys.teachersList() }); // 날짜별 명단 포함
queryClient.invalidateQueries({ queryKey: ["teacher-attendance"] });
// 대시보드의 /attendances/summary/daily 쿼리도 무효화
```

## 3. 선택: 등록일 입력

`POST /api/teacher`와 `PUT /api/teacher/{id}` 요청에 `registeredAt`("yyyy-MM-dd")을 넣을 수 있습니다. 등록할 때 생략하면 오늘, 수정할 때 생략하면 기존 값이 유지됩니다.

이 두 API의 응답은 `currentLeave`가 항상 `null`이니, 저장 후에는 목록을 다시 불러와 주세요.
