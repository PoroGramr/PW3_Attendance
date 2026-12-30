package com.jspark.pw3_attendant.service.Attendance.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;

public record DailyAttendanceStatsResponse(
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate date,
        int schoolYear,
        Counts students,
        Counts teachers
) {
    /**
     * totalCount는 나머지 다섯 상태의 합이며 longTermAbsentCount는 포함하지 않는다.
     */
    public record Counts(
            long attendCount,
            long lateCount,
            long absentCount,
            long otherCount,
            long uncheckedCount,
            long totalCount,
            long longTermAbsentCount,
            double attendanceRate
    ) {
        public static Counts of(long attend, long late, long absent, long other, long unchecked, long longTermAbsent) {
            long total = attend + late + absent + other + unchecked;
            double rate = total == 0 ? 0.0 : Math.round((attend + late) * 1000.0 / total) / 10.0;
            return new Counts(attend, late, absent, other, unchecked, total, longTermAbsent, rate);
        }
    }
}
