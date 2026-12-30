package com.jspark.pw3_attendant.repository.Student;

import com.jspark.pw3_attendant.domain.Student.Student;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StudentRepository extends JpaRepository<Student, Long> {
    List<Student> findAllByStudentClassesIsEmpty();

    @Query("SELECT s FROM Student s WHERE FUNCTION('YEAR', s.createdAt) = :year")
    List<Student> findAllByYear(@Param("year") int year);

    // 특정 날짜까지 등록했거나 그날 출석 기록이 있는 학생 수
    @Query("""
            SELECT COUNT(s) FROM Student s
            WHERE COALESCE(s.registeredAt, CAST(s.createdAt AS LocalDate)) <= :date
               OR EXISTS (
                    SELECT a.id FROM Attendance a
                    WHERE a.studentClass.student.id = s.id AND a.date = :date
                      AND a.status <> com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus.UNCHECKED)
            """)
    long countRosterOn(@Param("date") LocalDate date);

    List<Student> findAllByCreatedAtAfter(LocalDateTime dateTime);

    @Query("SELECT s FROM Student s WHERE MONTH(s.birth) = :month AND s.deletedAt IS NULL AND NOT (MONTH(s.birth) = 1 AND DAY(s.birth) = 1) ORDER BY DAY(s.birth)")
    List<Student> findByBirthMonth(@Param("month") int month);

    // 재학생만 조회 (졸업하지 않은 학생)
    List<Student> findAllByIsGraduatedFalse();

    // 졸업생만 조회
    List<Student> findAllByIsGraduatedTrue();
}
