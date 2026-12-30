package com.jspark.pw3_attendant.service.Teacher.dto;

import com.jspark.pw3_attendant.domain.Teacher.TeacherLeave;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record TeacherLeaveRequest(
    @NotNull(message = "휴직 시작일을 입력해 주세요.") LocalDate startDate,
    LocalDate returnDate,
    @NotNull(message = "휴직 사유를 선택해 주세요.") TeacherLeave.Reason reason,
    @Size(max = 255, message = "메모는 255자 이하여야 합니다.") String memo
) {
}
