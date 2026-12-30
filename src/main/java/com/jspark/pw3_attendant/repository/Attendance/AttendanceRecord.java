package com.jspark.pw3_attendant.repository.Attendance;

import com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus;
import java.time.LocalDate;

/** 장기 미출석/연속 출석 계산용 경량 이력 */
public record AttendanceRecord(Long studentId, LocalDate date, AttendanceStatus status) {
}
