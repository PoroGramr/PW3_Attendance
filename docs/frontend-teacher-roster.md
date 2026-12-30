# 교사 명단을 날짜 기준으로 보여주기 (프론트 전달용)

- 급하지 않습니다. [출석 API 변경사항](frontend-attendance-changes.md) 1~3번과 [장기 미출석 문서](frontend-long-term-absence.md)를 먼저 적용해 주세요.
- 적용 전에도 화면은 깨지지 않습니다. 과거 날짜의 교사 명단이 지금처럼 현재 교사 전체로 보일 뿐입니다.

## 무엇이 바뀌나

지금은 12월에 등록한 교사가 3월 출석부에도 "미체크"로 나오고, 그만둔 교사는 실제로 봉사한 날짜에서도 사라집니다. 이제 백엔드가 날짜별 명단을 줍니다.

> 그 날짜의 명단 = 그날까지 등록했고 아직 삭제되지 않은 교사 + 그날 출석·지각한 교사

휴직 중인 교사도 이 명단에서 빠집니다. 자세한 내용은 [교사 휴직 문서](frontend-teacher-leave.md)에 있습니다.

## 1. 교사 목록에 `date` 보내기

```
GET /api/teacher?date=2026-12-27   그 날짜의 명단 (이후 삭제된 교사 포함)
GET /api/teacher                   현재 교사 전체 (지금과 같음)
```

응답 형식은 같고 `registeredAt`("yyyy-MM-dd")만 추가됐습니다. 이후 삭제된 교사는 `deletedAt`에 값이 있습니다.

```ts
// app/(shared)/(api)/teacher.ts
export const getTeacherList = async (date?: string) => {
  const response = await axios.get(`${process.env.API_URL}/teacher`, { params: { date } });
  return response.data;
};

// app/(shared)/(api)/queryKeys.ts
teachersList: (date?: string) => (date ? ["teachers-list", date] as const : ["teachers-list"] as const),
```

**주의:** 지금은 `queryFn: getTeacherList`로 함수를 그대로 넘기는 곳이 많습니다. 그대로 두면 React Query가 첫 번째 인자로 넘기는 객체가 `date`로 들어가서 요청이 실패합니다. **모든 호출을 화살표 함수로 바꿔 주세요.**

| 파일 | 변경 |
|---|---|
| `app/(app)/management/components/AttendanceRoster.tsx:79` | `teachersList(selectedDate)`, `() => getTeacherList(selectedDate)` |
| `components/attendance/LiveAttendance.tsx:30` | `teachersList(date)`, `() => getTeacherList(date)` |
| `app/(app)/management/components/TeacherManagement.tsx:41` | `() => getTeacherList()` (전체) |
| `app/(app)/management/components/FindClassList.tsx:58` | `() => getTeacherList()` (전체) |
| `app/(app)/dashboard/components/TeacherAttendanceSummaryCard.tsx:15` | `/attendances/summary/daily`로 바꾸면 필요 없어짐. 그전까지는 `() => getTeacherList()` |

`NewPeople.tsx`의 `invalidateQueries({ queryKey: queryKeys.teachersList() })`는 그대로 두면 됩니다. 날짜별 캐시도 함께 갱신됩니다.

## 2. 삭제된 교사 행은 체크를 막기

`deletedAt`이 있는 교사는 과거 기록을 보여주기만 하고, 출석 버튼은 비활성화해 주세요. 출석 저장 API가 삭제된 교사를 받지 않아 오류가 납니다.

## 3. 선택: 등록일 입력

`POST /api/teacher`와 `PUT /api/teacher/{id}` 요청에 `registeredAt`("yyyy-MM-dd")을 넣을 수 있습니다. 등록할 때 생략하면 오늘, 수정할 때 생략하면 기존 값이 유지됩니다.

## 프론트 수정 없이 바뀌는 것

아래 API는 이미 날짜를 받고 있어서 바로 날짜별 명단 기준으로 나옵니다.

- `/api/attendance/teachers/status?date=`
- `/api/attendances/summary-by-date`
- `/api/attendances/summary/daily`의 `teachers`
