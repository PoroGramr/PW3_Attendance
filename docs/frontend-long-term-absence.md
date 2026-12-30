# 장기 미출석·연속 출석 표시와 통계 API (프론트 전달용)

- 백엔드는 2026-12-30에 운영(`https://pw3.porogramr.com`) 배포가 끝났습니다. 기존 필드는 그대로이고 값만 추가됐습니다.
- 명단 요청에 `date`를 보내는 작업([출석 API 변경사항](frontend-attendance-changes.md) 1번)을 먼저 적용해 주세요. `date`가 없으면 오늘 기준으로 계산됩니다.
- 통계 페이지에는 새 기준이 이미 적용됐습니다. 대시보드와 출석 페이지가 바뀌기 전까지는 **화면끼리 출석률이 다르게 보입니다.** (2026-12-27 예: 기존 51.0%, 새 기준 79.8%)

## 1. 명단에 장기 미출석과 연속 출석 표시

`GET /api/student-classes/school-year/{schoolYear}?date=`의 학생 항목에 값 4개가 추가됐습니다. 기존 필드는 그대로입니다.

```json
{
  "id": 321,
  "studentId": 45,
  "studentName": "홍길동",
  "longTermAbsent": false,
  "lastAttendedDate": "2026-12-27",
  "attendanceStreak": 5,
  "lateStreak": 3
}
```

| 필드 | 의미 |
|---|---|
| `longTermAbsent` | `date` 이전 예배 4번을 모두 빠졌고 `date`에도 나오지 않은 학생. 등록 후 예배 4번이 지나지 않은 학생은 `false` |
| `lastAttendedDate` | 마지막 출석(지각 포함)일. 기록이 없으면 `null` |
| `attendanceStreak` | 연속 출석 주 수. 지각도 출석으로 셉니다 |
| `lateStreak` | 연속 지각 주 수. 정시에 출석하면 0이 됩니다 |

- 오늘 아직 체크하지 않은 학생은 지난주까지의 연속 기록이 나오고, 체크 후 명단을 다시 불러오면 1 늘어납니다.
- 출석한 사람이 아무도 없는 일요일은 예배가 없던 주로 보고 세지 않습니다. 학년도가 바뀌어도 이어서 셉니다.

**표시 방법(제안)** — 배지는 하나만, 위에서부터 먼저 해당하는 것을 보여줍니다.

1. `longTermAbsent` → `장기 미출석 · 마지막 11/8` (`lastAttendedDate`가 `null`이면 `출석 기록 없음`)
2. `lateStreak >= 3` → `3주째 지각`
3. `attendanceStreak >= 2` → `5주째 출석`

- 장기 미출석 학생을 **명단에서 숨기지 말아 주세요.** 다시 나왔을 때 체크할 수 있어야 합니다.
- 셀프 출석처럼 학생이 보는 화면에는 `n주째 출석`만 보여주는 것을 권장합니다.
- 출석 페이지 상단의 전체 인원과 출석률(`components/attendance/rosterData.ts`)은 체크 즉시 바뀌어야 하므로 화면에서 계산하되, **장기 미출석이면서 아직 출석·지각이 아닌 학생은 빼 주세요.** 그래야 아래 통계와 숫자가 같습니다.

### 타입과 수정할 곳

```ts
export interface StudentClassStudentItem {
  id: number;            // studentClassId
  studentId: number;
  studentName: string;
  longTermAbsent: boolean;
  lastAttendedDate: string | null; // yyyy-MM-dd
  attendanceStreak: number;
  lateStreak: number;
}
```

| 파일 | 변경 |
|---|---|
| `app/(shared)/(api)/student.ts` | 위 타입 반영 |
| `app/(shared)/(hooks)/useStudentAttendance.ts:83-91` | 네 값을 `students`에 그대로 전달 |
| `components/attendance/StudentAttendance.tsx` | `people`에 값 전달 |
| `components/attendance/rosterData.ts` | `Person`에 값 추가, `summary()`에서 아래 규칙으로 제외 |
| `components/attendance/MemberName.tsx` | 배지 표시 |

`summary()`는 지금 상태 배열만 받으므로, 부르는 쪽에서 먼저 걸러 넘기면 됩니다.

```ts
// 장기 미출석이면서 아직 출석·지각이 아닌 학생은 집계에서 뺀다
const counted = people.filter(
  ({ longTermAbsent, status }) => !longTermAbsent || status === "ATTEND" || status === "LATE"
);
summary(counted.map(({ status }) => status));
```

## 2. 대시보드 통계 API

대시보드가 명단으로 직접 계산하던 출석 현황을 백엔드가 계산해서 줍니다.

```
GET /api/attendances/summary/daily?date=2026-12-27
```

```json
{
  "date": "2026-12-27",
  "schoolYear": 2026,
  "students": {
    "attendCount": 26,
    "lateCount": 73,
    "absentCount": 0,
    "otherCount": 0,
    "uncheckedCount": 25,
    "totalCount": 124,
    "longTermAbsentCount": 70,
    "attendanceRate": 79.8
  },
  "teachers": {
    "attendCount": 31,
    "lateCount": 8,
    "absentCount": 0,
    "otherCount": 0,
    "uncheckedCount": 14,
    "totalCount": 53,
    "longTermAbsentCount": 0,
    "attendanceRate": 73.6
  }
}
```

- `totalCount`는 앞의 다섯 값을 더한 것이고, **장기 미출석은 들어 있지 않습니다.**
- `attendanceRate`는 지각을 포함한 퍼센트입니다(소수 첫째 자리).
- 교사의 `longTermAbsentCount`는 항상 0입니다.
- 학년도는 날짜의 연도로 서버가 정하므로 보내지 않아도 됩니다.

바꿀 곳: `AttendanceSummaryCard.tsx`, `TeacherAttendanceSummaryCard.tsx`, `AttendanceCard.tsx`에서 이 API를 쓰고 `attendanceStats.ts`는 제거합니다. 출석을 체크하거나 실시간 메시지를 받으면 이 쿼리도 무효화(`invalidateQueries`)해 주세요.

출석률이 전보다 크게 올라가므로 `장기 미출석 70명 제외`처럼 `longTermAbsentCount`를 함께 표시해 주세요.

## 3. 기존 통계 API 변경

아래 API에도 `longTermAbsentCount`가 추가됐고 전체 인원에서 장기 미출석이 빠집니다. 출석한 학생은 항상 전체 인원에 들어갑니다.

- `/api/attendances/summary/sundays`
- `/api/attendances/summary/grades/sundays` (`sundayStats` 항목)
- `/api/attendances/classrooms/{classRoomId}/sundays/summary`
- 월간 반별 리포트의 반 항목
