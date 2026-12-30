# 교사 휴직·복귀 기능 (프론트 전달용)

입대, 유학 등으로 잠시 떠난 교사를 삭제하지 않고 **휴직 기간**으로 관리합니다. 기존 출석 기록은 그대로 남습니다.

- 백엔드는 2026-12-30에 운영(`https://pw3.porogramr.com`) 배포가 끝났습니다.
- 출석 화면에 반영하려면 [교사 명단 문서](frontend-teacher-roster.md)의 `date` 보내기를 먼저 적용해 주세요. 그러면 출석 화면은 추가 작업이 없습니다.
- 이 문서에서 새로 만들 것은 **교사 관리 화면의 휴직·복귀 기능**입니다.

## 동작

| 상황 | 출석 명단과 출석률 |
|---|---|
| 휴직 시작일 전 | 평소처럼 나옴 |
| 시작일부터 복귀일 전날까지 | 빠짐 |
| 복귀일부터 | 다시 나옴 |
| 휴직 중 하루 출석한 날(휴가 등) | 그날만 나옴. 휴직은 유지 |

교사 관리 화면에서 쓰는 `GET /api/teacher`(날짜 없음)에는 휴직 중인 교사도 **계속 나옵니다.**

## 1. 교사 응답에 `currentLeave` 추가

`GET /api/teacher`, `GET /api/teacher/{id}`에 추가됩니다. 오늘 휴직 중이 아니면 `null`입니다. `?date=`를 보내면 그 날짜 기준입니다.

```json
{
  "id": 12,
  "name": "홍길동",
  "currentLeave": {
    "id": 3,
    "startDate": "2027-02-01",
    "returnDate": null,
    "reason": "MILITARY",
    "memo": "2028년 8월 전역 예정"
  }
}
```

등록·수정(`POST`, `PUT /api/teacher`) 응답의 `currentLeave`는 항상 `null`이니, 저장 후에는 목록을 다시 불러와 주세요.

```ts
export type LeaveReason = "MILITARY" | "STUDY_ABROAD" | "OTHER"; // 입대 | 유학 | 기타

export interface TeacherLeave {
  id: number;
  startDate: string;          // yyyy-MM-dd
  returnDate: string | null;  // 다시 나오는 첫날. null이면 복귀 미정
  reason: LeaveReason;
  memo: string | null;
}
```

## 2. 휴직 API

| 메서드 | 주소 | 설명 | 성공 |
|---|---|---|---|
| `GET` | `/api/teacher/{teacherId}/leaves` | 휴직 기록 전체(최근 순, 예정 포함) | `200` |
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

**오류** — `message`를 그대로 보여주면 됩니다.

| 상태 | `code` | 경우 |
|---|---|---|
| `400` | `VALIDATION_FAILED` | 시작일이나 사유 누락. 항목별 메시지도 함께 옵니다 |
| `400` | `INVALID_LEAVE_PERIOD` | 복귀일이 시작일과 같거나 앞섬 |
| `404` | `TEACHER_NOT_FOUND`, `TEACHER_LEAVE_NOT_FOUND` | 없는 교사 또는 기록 |
| `409` | `TEACHER_LEAVE_OVERLAPPED` | 기존 휴직 기간과 겹침 |

## 3. 화면 제안

**교사 목록** (`TeacherManagement.tsx`) — `currentLeave`가 있으면 이름 옆에 `휴직 중 · 입대` 배지를 붙입니다. `returnDate`가 있으면 `휴직 중 · 유학 (3/7 복귀)`처럼 보여줍니다.

**교사 상세** (`NewPeople.tsx`, 수정 모드이고 `type === "teacher"`일 때)

- 휴직 중이 아니면 `휴직 처리` 버튼: 시작일(기본 오늘), 사유, 복귀 예정일(선택), 메모 입력
- 휴직 중이면 `복귀 처리` 버튼: 복귀일(기본 오늘) 입력
- 아직 시작하지 않은 휴직은 `currentLeave`에 나오지 않습니다. 예정된 휴직까지 보여주려면 `GET .../leaves`를 쓰세요.
- 삭제 버튼 근처에 `잠시 쉬는 선생님은 삭제 대신 휴직 처리를 이용해 주세요` 안내를 권장합니다.

저장 후에는 목록과 출석 통계를 함께 갱신해 주세요.

```ts
queryClient.invalidateQueries({ queryKey: queryKeys.teachers() });
queryClient.invalidateQueries({ queryKey: queryKeys.teachersList() }); // 날짜별 명단 포함
queryClient.invalidateQueries({ queryKey: ["teacher-attendance"] });
// 대시보드의 /attendances/summary/daily 쿼리도 무효화
```

담임 반은 휴직해도 자동으로 해제되지 않습니다. 다른 교사를 배정하려면 기존 반 배정 화면을 쓰면 됩니다.
