package com.jspark.pw3_attendant.service.Attendance;

import com.jspark.pw3_attendant.repository.Attendance.AttendanceRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AttendanceHistoryLoader {

    private final AttendanceRepository attendanceRepository;

    public AttendanceHistory loadUntil(LocalDate date) {
        return new AttendanceHistory(attendanceRepository.findRecordsUntil(date), LocalDate.now());
    }
}
