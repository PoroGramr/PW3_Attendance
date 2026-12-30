package com.jspark.pw3_attendant.repository.StudentClass;

import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StudentClassRepository extends JpaRepository<StudentClass, Long> {
    // 학생 + 연도 기준으로 학생-반 매핑 찾기
    Optional<StudentClass> findByStudentIdAndSchoolYear(Long studentId, Integer schoolYear);

    // 반 + 연도 기준으로 모든 학생-반 매핑 조회
    List<StudentClass> findAllByClassRoomIdAndSchoolYear(Long classRoomId, Integer schoolYear);

    @EntityGraph(attributePaths = { "student", "classRoom" })
    List<StudentClass> findAllBySchoolYear(Integer schoolYear);

    @EntityGraph(attributePaths = { "student", "classRoom" })
    List<StudentClass> findAllByClassRoom_IdAndSchoolYear(Long classRoomId, Integer schoolYear);

    long countBySchoolYear(Integer schoolYear);

    long countByClassRoomIdAndSchoolYear(Long classRoomId, Integer schoolYear);

    @EntityGraph(attributePaths = { "classRoom" })
    List<StudentClass> findAllByStudent(Student student);

    boolean existsByStudentAndSchoolYear(Student student, Integer schoolYear);

    long countByClassRoom_SchoolTypeAndClassRoom_GradeAndSchoolYear(
            ClassRoom.SchoolType schoolType,
            Integer grade,
            Integer schoolYear);

    // 특정 날짜 명단 기준 학년별 학생 수 (등록 전 학생 제외, 그날 출석 기록이 있으면 포함)
    @Query("""
            SELECT
                cr.schoolType as schoolType,
                cr.grade as grade,
                sc.schoolYear as schoolYear,
                COUNT(sc.id) as totalCount
            FROM StudentClass sc
            JOIN sc.classRoom cr
            WHERE sc.schoolYear = :schoolYear
              AND (NOT EXISTS (
                    SELECT s.id FROM Student s
                    WHERE s.id = sc.student.id
                      AND COALESCE(s.registeredAt, CAST(s.createdAt AS LocalDate)) > :date)
                OR EXISTS (
                    SELECT a.id FROM Attendance a
                    WHERE a.studentClass.id = sc.id AND a.date = :date
                      AND a.status <> com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus.UNCHECKED))
            GROUP BY cr.schoolType, cr.grade, sc.schoolYear
            """)
    List<GradeStudentCountProjection> findGradeStudentCountsOn(
            @Param("schoolYear") Integer schoolYear, @Param("date") LocalDate date);

    // 특정 날짜 명단 기준 반 학생 수
    @Query("""
            SELECT COUNT(sc.id) FROM StudentClass sc
            WHERE sc.classRoom.id = :classRoomId
              AND sc.schoolYear = :schoolYear
              AND (NOT EXISTS (
                    SELECT s.id FROM Student s
                    WHERE s.id = sc.student.id
                      AND COALESCE(s.registeredAt, CAST(s.createdAt AS LocalDate)) > :date)
                OR EXISTS (
                    SELECT a.id FROM Attendance a
                    WHERE a.studentClass.id = sc.id AND a.date = :date
                      AND a.status <> com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus.UNCHECKED))
            """)
    long countRosterByClassRoom(
            @Param("classRoomId") Long classRoomId,
            @Param("schoolYear") Integer schoolYear,
            @Param("date") LocalDate date);

    // Projection 인터페이스
    interface GradeStudentCountProjection {
        ClassRoom.SchoolType getSchoolType();

        Integer getGrade();

        Integer getSchoolYear();

        Long getTotalCount();
    }

    Optional<StudentClass> findTopByStudentIdOrderBySchoolYearDesc(Long studentId);

    // N+1 방지: ClassRoom을 함께 조회
    @EntityGraph(attributePaths = { "classRoom" })
    @Query("SELECT sc FROM StudentClass sc")
    List<StudentClass> findAllWithClassRoom();
}
