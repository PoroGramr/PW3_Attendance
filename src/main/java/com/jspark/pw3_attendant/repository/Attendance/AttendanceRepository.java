package com.jspark.pw3_attendant.repository.Attendance;

import com.jspark.pw3_attendant.domain.Attendance.Attendance;
import com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

        @Query("SELECT new com.jspark.pw3_attendant.repository.Attendance.AttendanceRecord("
                        + "sc.student.id, a.date, a.status) FROM Attendance a JOIN a.studentClass sc "
                        + "WHERE a.date <= :until AND a.status <> "
                        + "com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus.UNCHECKED")
        List<AttendanceRecord> findRecordsUntil(@Param("until") LocalDate until);

        // 특정 학생-반 매핑(studentClassId)로 모든 출석 기록 조회
        List<Attendance> findAllByStudentClassId(Long studentClassId);

        // 학생 기준 전체 출석 기록 (반/학년도가 바뀌어도 이어서 조회)
        @EntityGraph(attributePaths = "studentClass")
        List<Attendance> findAllByStudentClass_Student_IdOrderByDateAsc(Long studentId);

        // 특정 학생-반 매핑(studentClassId) + 특정 날짜(date) 출석 기록 조회
        List<Attendance> findAllByStudentClassIdAndDate(Long studentClassId, LocalDate date);

        Optional<Attendance> findByStudentClassIdAndDate(Long studentClassId, LocalDate date); // 🔥 딱 1개만 조회용

        // 특정 반(classRoomId) + 특정 연도(schoolYear) + 날짜(date)로 출석 조회 (확장용, 선택)
        // -> 필요 시 Query 추가 가능

        @Query("SELECT DISTINCT a.date FROM Attendance a "
                        + "WHERE CAST(FUNCTION('dayofweek', a.date) AS integer) = 1 ORDER BY a.date DESC")
        List<LocalDate> findDistinctSundays();

        long countByDateAndStatus(LocalDate date, AttendanceStatus status);

        long countByDateAndStatusIn(LocalDate date, List<AttendanceStatus> statuses);

        // 이후 삭제된 학생의 이름도 필요해서 @Where가 적용되지 않는 네이티브 쿼리를 쓴다
        @Query(nativeQuery = true, value = """
                        SELECT sc.class_room_id AS classRoomId, s.name AS studentName
                        FROM attendance a
                        JOIN student_class sc ON sc.id = a.student_class_id
                        JOIN student s ON s.id = sc.student_id
                        WHERE a.date = :date AND a.status IN ('ATTEND', 'LATE')
                        """)
        List<AttendedStudentName> findAttendedStudentNames(@Param("date") LocalDate date);

        interface AttendedStudentName {
                Long getClassRoomId();

                String getStudentName();
        }

        @Query("SELECT COUNT(a) FROM Attendance a " +
                        "JOIN a.studentClass sc " +
                        "WHERE sc.classRoom.id = :classRoomId " +
                        "AND a.date = :date " +
                        "AND a.status IN ('ATTEND', 'LATE')")
        long countByClassRoomIdAndDateAndStatusIn(@Param("classRoomId") Long classRoomId,
                        @Param("date") LocalDate date);

        List<Attendance> findAllByStudentClassInAndDate(List<StudentClass> studentClasses, LocalDate date);

        List<Attendance> findByDateBetweenAndStatusIn(LocalDate startDate, LocalDate endDate,
                        List<AttendanceStatus> statuses);

        @Query("SELECT a FROM Attendance a " +
                        "JOIN FETCH a.studentClass sc " +
                        "JOIN FETCH sc.student " +
                        "JOIN FETCH sc.classRoom " +
                        "WHERE a.date BETWEEN :startDate AND :endDate " +
                        "AND a.status IN :statuses")
        List<Attendance> findByDateBetweenAndStatusInWithStudentClass(
                        @Param("startDate") LocalDate startDate,
                        @Param("endDate") LocalDate endDate,
                        @Param("statuses") List<AttendanceStatus> statuses);

        @Query("SELECT a FROM Attendance a " +
                        "JOIN FETCH a.studentClass sc " +
                        "JOIN FETCH sc.student " +
                        "JOIN FETCH sc.classRoom " +
                        "WHERE a.date BETWEEN :startDate AND :endDate " +
                        "AND sc.schoolYear = :schoolYear " +
                        "AND a.status IN :statuses")
        List<Attendance> findByDateBetweenAndSchoolYearAndStatusInWithStudentClass(
                        @Param("startDate") LocalDate startDate,
                        @Param("endDate") LocalDate endDate,
                        @Param("schoolYear") Integer schoolYear,
                        @Param("statuses") List<AttendanceStatus> statuses);

        // 일요일만 필터링하는 버전 (DAYOFWEEK = 1 is Sunday in MySQL)
        @Query("SELECT a FROM Attendance a " +
                        "JOIN FETCH a.studentClass sc " +
                        "JOIN FETCH sc.student " +
                        "JOIN FETCH sc.classRoom " +
                        "WHERE a.date BETWEEN :startDate AND :endDate " +
                        "AND CAST(FUNCTION('dayofweek', a.date) AS integer) = 1 " +
                        "AND a.status IN :statuses")
        List<Attendance> findSundayAttendanceByDateBetweenAndStatusIn(
                        @Param("startDate") LocalDate startDate,
                        @Param("endDate") LocalDate endDate,
                        @Param("statuses") List<AttendanceStatus> statuses);

        @Query("SELECT COUNT(a) FROM Attendance a " +
                        "JOIN a.studentClass sc " +
                        "JOIN sc.classRoom cr " +
                        "WHERE cr.schoolType = :schoolType " +
                        "AND cr.grade = :grade " +
                        "AND a.date = :date " +
                        "AND sc.schoolYear = :schoolYear " +
                        "AND a.status IN ('ATTEND', 'LATE')")
        long countByGradeAndDateAndStatusIn(
                        @Param("schoolType") ClassRoom.SchoolType schoolType,
                        @Param("grade") Integer grade,
                        @Param("date") LocalDate date,
                        @Param("schoolYear") Integer schoolYear);

        // 배치 조회: 여러 일요일에 대한 학년별 출석 통계 (N+1 문제 해결)
        @Query("""
                        SELECT
                            cr.schoolType as schoolType,
                            cr.grade as grade,
                            a.date as date,
                            sc.schoolYear as schoolYear,
                            COUNT(a.id) as attendedCount
                        FROM Attendance a
                        JOIN a.studentClass sc
                        JOIN sc.classRoom cr
                        WHERE a.date IN :sundays
                          AND a.status IN (com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus.ATTEND,
                                           com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus.LATE)
                        GROUP BY cr.schoolType, cr.grade, a.date, sc.schoolYear
                        """)
        List<GradeAttendanceProjection> findGradeAttendanceStats(@Param("sundays") List<LocalDate> sundays);

        // Projection 인터페이스
        interface GradeAttendanceProjection {
                ClassRoom.SchoolType getSchoolType();

                Integer getGrade();

                LocalDate getDate();

                Integer getSchoolYear();

                Long getAttendedCount();
        }
}
