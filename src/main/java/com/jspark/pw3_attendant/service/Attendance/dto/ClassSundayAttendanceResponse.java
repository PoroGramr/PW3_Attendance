package com.jspark.pw3_attendant.service.Attendance.dto;

import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ClassSundayAttendanceResponse {
    private LocalDate sunday;
    private long attendedCount;
    private long totalCount; // 장기 미출석 제외
    private long longTermAbsentCount;
}
