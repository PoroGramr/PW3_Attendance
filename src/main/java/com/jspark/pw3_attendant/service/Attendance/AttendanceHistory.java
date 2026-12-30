package com.jspark.pw3_attendant.service.Attendance;

import com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import com.jspark.pw3_attendant.repository.Attendance.AttendanceRecord;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * 학생별 출석 이력으로 장기 미출석과 연속 출석을 계산한다. 명단과 모든 통계가 이 기준을 함께 쓴다.
 * 학생 ID 기준이라 반이나 학년도가 바뀌어도 이어지고, 아무도 출석하지 않은 일요일은 예배가 없던 주로 보고 세지 않는다.
 */
public class AttendanceHistory {

    /** 이 횟수만큼 연속으로 일요일에 나오지 않으면 장기 미출석 */
    public static final int LONG_TERM_ABSENT_WEEKS = 4;

    private final Map<Long, TreeMap<LocalDate, AttendanceStatus>> recordsByStudentId = new HashMap<>();
    private final TreeSet<LocalDate> heldSundays = new TreeSet<>();
    private final LocalDate today;

    public AttendanceHistory(List<AttendanceRecord> records, LocalDate today) {
        this.today = today;
        for (AttendanceRecord record : records) {
            recordsByStudentId.computeIfAbsent(record.studentId(), key -> new TreeMap<>())
                    .merge(record.date(), record.status(), (a, b) -> isPresent(a) ? a : b);
            if (isPresent(record.status()) && record.date().getDayOfWeek() == DayOfWeek.SUNDAY) {
                heldSundays.add(record.date());
            }
        }
    }

    /** date 이전 4번의 예배에 모두 빠졌고 date에도 나오지 않았으면 장기 미출석. 그 기간 중에 등록한 학생은 제외한다. */
    public boolean isLongTermAbsent(Student student, LocalDate date) {
        LocalDate windowStart = date;
        for (int i = 0; i < LONG_TERM_ABSENT_WEEKS; i++) {
            windowStart = heldSundays.lower(windowStart);
            if (windowStart == null) {
                return false;
            }
        }
        LocalDate lastAttended = lastAttendedDate(student.getId(), date);
        return student.isRegisteredOn(windowStart) && (lastAttended == null || lastAttended.isBefore(windowStart));
    }

    /** date까지의 마지막 출석(지각 포함)일. 없으면 null */
    public LocalDate lastAttendedDate(Long studentId, LocalDate date) {
        return recordsOf(studentId).headMap(date, true).descendingMap().entrySet().stream()
                .filter(entry -> isPresent(entry.getValue()))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
    }

    /** date까지 연속 출석한 주 수 (지각도 출석으로 센다) */
    public int attendanceStreak(Long studentId, LocalDate date) {
        return streak(studentId, date, false);
    }

    /** date까지 연속 지각한 주 수 */
    public int lateStreak(Long studentId, LocalDate date) {
        return streak(studentId, date, true);
    }

    private int streak(Long studentId, LocalDate date, boolean lateOnly) {
        TreeMap<LocalDate, AttendanceStatus> records = recordsOf(studentId);
        int weeks = 0;
        for (LocalDate sunday : heldSundays.headSet(date, true).descendingSet()) {
            AttendanceStatus status = records.get(sunday);
            if (status == null && !sunday.isBefore(today)) {
                continue; // 오늘은 아직 체크 전일 수 있으므로 지난주까지의 기록을 유지한다
            }
            if (lateOnly ? status != AttendanceStatus.LATE : !isPresent(status)) {
                break;
            }
            weeks++;
        }
        return weeks;
    }

    public long countPresent(LocalDate date) {
        return countStatus(date, AttendanceStatus.ATTEND) + countStatus(date, AttendanceStatus.LATE);
    }

    public long countPresent(Collection<StudentClass> studentClasses, LocalDate date) {
        return studentClasses.stream().filter(sc -> isPresentOn(sc.getStudent().getId(), date)).count();
    }

    public long countStatus(LocalDate date, AttendanceStatus status) {
        return recordsByStudentId.values().stream().filter(records -> records.get(date) == status).count();
    }

    public boolean isPresentOn(Long studentId, LocalDate date) {
        return isPresent(statusOn(studentId, date));
    }

    public AttendanceStatus statusOn(Long studentId, LocalDate date) {
        return recordsOf(studentId).get(date);
    }

    /** 통계의 전체 인원에 들어가지만 그날 나오지 않은 학생 (삭제, 등록 전, 장기 미출석 제외) */
    public Stream<StudentClass> missing(Collection<StudentClass> studentClasses, LocalDate date) {
        return enrolledButNotPresent(studentClasses, date)
                .filter(sc -> !isLongTermAbsent(sc.getStudent(), date));
    }

    public long countLongTermAbsent(Collection<StudentClass> studentClasses, LocalDate date) {
        return enrolledButNotPresent(studentClasses, date)
                .filter(sc -> isLongTermAbsent(sc.getStudent(), date))
                .count();
    }

    private Stream<StudentClass> enrolledButNotPresent(Collection<StudentClass> studentClasses, LocalDate date) {
        return studentClasses.stream()
                .filter(sc -> sc.getStudent().getDeletedAt() == null && sc.getStudent().isRegisteredOn(date))
                .filter(sc -> !isPresentOn(sc.getStudent().getId(), date));
    }

    private TreeMap<LocalDate, AttendanceStatus> recordsOf(Long studentId) {
        return recordsByStudentId.getOrDefault(studentId, new TreeMap<>());
    }

    private static boolean isPresent(AttendanceStatus status) {
        return status == AttendanceStatus.ATTEND || status == AttendanceStatus.LATE;
    }
}
