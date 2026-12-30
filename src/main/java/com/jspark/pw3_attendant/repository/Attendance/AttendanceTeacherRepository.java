package com.jspark.pw3_attendant.repository.Attendance;

import com.jspark.pw3_attendant.domain.Attendance.AttendanceTeacher;
import com.jspark.pw3_attendant.domain.Attendance.AttendanceTeacher.AttendanceStatus;
import com.jspark.pw3_attendant.domain.Teacher.Teacher;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AttendanceTeacherRepository extends JpaRepository<AttendanceTeacher, Long> {

    // 선생님과 날짜에 해당하는 출석 기록 조회
    Optional<AttendanceTeacher> findByTeacherAndDate(Teacher teacher, LocalDate date);

    // 선생님과 날짜에 해당하는 출석 기록이 존재하는지 확인
    boolean existsByTeacherAndDate(Teacher teacher, LocalDate date);

    // 삭제된 교사는 @Where 때문에 로딩할 수 없어 기록을 함께 읽으면 조회 전체가 실패하므로 제외한다
    @Query("SELECT a FROM AttendanceTeacher a JOIN FETCH a.teacher t WHERE a.date = :date AND t.deletedAt IS NULL")
    List<AttendanceTeacher> findByDate(@Param("date") LocalDate date);

    // 삭제된 교사의 기록이 있어도 조회되도록 교사 엔티티를 읽지 않는다
    @Query("SELECT a.teacher.id AS teacherId, a.status AS status FROM AttendanceTeacher a WHERE a.date = :date")
    List<TeacherStatus> findStatusesByDate(@Param("date") LocalDate date);

    interface TeacherStatus {
        Long getTeacherId();

        AttendanceStatus getStatus();
    }

    long countByDateAndStatusIn(LocalDate date, List<AttendanceStatus> statuses);

    boolean existsByTeacher(Teacher teacher);
}
