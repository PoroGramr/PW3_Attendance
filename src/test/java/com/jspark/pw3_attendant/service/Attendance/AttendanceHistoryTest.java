package com.jspark.pw3_attendant.service.Attendance;

import static org.assertj.core.api.Assertions.assertThat;

import com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.repository.Attendance.AttendanceRecord;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AttendanceHistoryTest {

    private static final long STUDENT = 1L;
    private static final long OTHERS = 99L; // 매주 나와서 예배가 있던 주를 만든다
    private static final LocalDate W1 = LocalDate.of(2026, 11, 29);
    private static final LocalDate LATER = LocalDate.of(2027, 6, 1);

    @Test
    @DisplayName("이전 4번을 모두 빠져야 장기 미출석이고, 당일 결석은 횟수에 넣지 않는다")
    void longTermAbsentAfterFourMisses() {
        AttendanceHistory history = history(LATER, 7, record(1, AttendanceStatus.LATE));
        Student student = student(W1.minusYears(1));
        assertThat(history.isLongTermAbsent(student, week(5))).isFalse(); // 2~4주 = 3번 결석
        assertThat(history.isLongTermAbsent(student, week(6))).isTrue();  // 2~5주 = 4번 결석, 해가 바뀌어도 이어짐
        assertThat(week(6).getYear()).isEqualTo(2027);
        assertThat(history.lastAttendedDate(STUDENT, week(6))).isEqualTo(W1);
    }

    @Test
    @DisplayName("다시 출석한 날 바로 풀린다")
    void returnsOnAttendance() {
        AttendanceHistory history = history(LATER, 7, record(1, AttendanceStatus.ATTEND), record(6, AttendanceStatus.LATE));
        Student student = student(W1.minusYears(1));
        assertThat(history.isLongTermAbsent(student, week(6))).isFalse();
        assertThat(history.isLongTermAbsent(student, week(7))).isFalse();
    }

    @Test
    @DisplayName("등록 후 예배 4번이 지나기 전에는 장기 미출석이 아니다")
    void newStudentIsNotLongTermAbsent() {
        AttendanceHistory history = history(LATER, 7);
        Student student = student(week(2));
        assertThat(history.isLongTermAbsent(student, week(5))).isFalse();
        assertThat(history.isLongTermAbsent(student, week(6))).isTrue();
        assertThat(history.lastAttendedDate(STUDENT, week(6))).isNull();
    }

    @Test
    @DisplayName("이력이 4주보다 짧으면 아무도 장기 미출석이 아니다")
    void needsFourHeldSundays() {
        assertThat(history(LATER, 4).isLongTermAbsent(student(W1.minusYears(1)), week(4))).isFalse();
    }

    @Test
    @DisplayName("지각은 연속 출석을 유지하고, 정시 출석은 연속 지각을 끊는다")
    void streaks() {
        AttendanceHistory history = history(LATER, 5, record(2, AttendanceStatus.LATE),
                record(3, AttendanceStatus.ATTEND), record(4, AttendanceStatus.LATE), record(5, AttendanceStatus.LATE));
        assertThat(history.attendanceStreak(STUDENT, week(5))).isEqualTo(4);
        assertThat(history.lateStreak(STUDENT, week(5))).isEqualTo(2);
        assertThat(history.lateStreak(STUDENT, week(3))).isZero();
    }

    @Test
    @DisplayName("예배가 없던 주는 연속 기록을 끊지 않는다")
    void skipsSundayWithoutService() {
        List<AttendanceRecord> records = new ArrayList<>();
        for (int week : new int[] {1, 2, 4}) {
            records.add(new AttendanceRecord(OTHERS, week(week), AttendanceStatus.ATTEND));
            records.add(record(week, AttendanceStatus.ATTEND));
        }
        assertThat(new AttendanceHistory(records, LATER).attendanceStreak(STUDENT, week(4))).isEqualTo(3);
    }

    @Test
    @DisplayName("오늘 미체크면 지난주까지의 기록을 유지하고, 결석 기록이나 지난 날짜의 미체크는 끊는다")
    void todayUnchecked() {
        AttendanceRecord[] attended = {record(1, AttendanceStatus.ATTEND), record(2, AttendanceStatus.ATTEND)};
        assertThat(history(week(3), 3, attended).attendanceStreak(STUDENT, week(3))).isEqualTo(2);
        assertThat(history(LATER, 3, attended).attendanceStreak(STUDENT, week(3))).isZero();
        assertThat(history(week(3), 3, attended[0], attended[1], record(3, AttendanceStatus.ABSENT))
                .attendanceStreak(STUDENT, week(3))).isZero();
    }

    private static LocalDate week(int week) {
        return W1.plusWeeks(week - 1L);
    }

    private static AttendanceRecord record(int week, AttendanceStatus status) {
        return new AttendanceRecord(STUDENT, week(week), status);
    }

    private static AttendanceHistory history(LocalDate today, int heldWeeks, AttendanceRecord... own) {
        List<AttendanceRecord> records = new ArrayList<>(List.of(own));
        for (int i = 1; i <= heldWeeks; i++) {
            records.add(new AttendanceRecord(OTHERS, week(i), AttendanceStatus.ATTEND));
        }
        return new AttendanceHistory(records, today);
    }

    private static Student student(LocalDate registeredAt) {
        Student student = new Student();
        ReflectionTestUtils.setField(student, "id", STUDENT);
        student.setRegisteredAt(registeredAt);
        return student;
    }
}
