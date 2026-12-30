package com.jspark.pw3_attendant.service.StudentClass.dto;


import com.fasterxml.jackson.annotation.JsonFormat;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import com.jspark.pw3_attendant.service.Attendance.AttendanceHistory;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class StudentClassSummaryResponse {
    private long id;
    private Long studentId;
    private String studentName;
    private boolean longTermAbsent;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate lastAttendedDate;
    private int attendanceStreak;
    private int lateStreak;

    public static StudentClassSummaryResponse from(StudentClass sc, AttendanceHistory history, LocalDate date) {
        Student student = sc.getStudent();
        return new StudentClassSummaryResponse(
            sc.getId(),
            student.getId(),
            student.getName(),
            history.isLongTermAbsent(student, date),
            history.lastAttendedDate(student.getId(), date),
            history.attendanceStreak(student.getId(), date),
            history.lateStreak(student.getId(), date)
        );
    }
}
