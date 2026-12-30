package com.jspark.pw3_attendant.service.Teacher.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.jspark.pw3_attendant.domain.Teacher.TeacherLeave;
import java.time.LocalDate;

public record TeacherLeaveResponse(
    Long id,
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate startDate,
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate returnDate,
    TeacherLeave.Reason reason,
    String memo
) {

    public static TeacherLeaveResponse from(TeacherLeave leave) {
        return new TeacherLeaveResponse(leave.getId(), leave.getStartDate(), leave.getReturnDate(),
            leave.getReason(), leave.getMemo());
    }
}
