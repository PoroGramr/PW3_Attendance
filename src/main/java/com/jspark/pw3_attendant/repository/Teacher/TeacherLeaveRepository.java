package com.jspark.pw3_attendant.repository.Teacher;

import com.jspark.pw3_attendant.domain.Teacher.TeacherLeave;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeacherLeaveRepository extends JpaRepository<TeacherLeave, Long> {

    List<TeacherLeave> findAllByTeacherIdOrderByStartDateDesc(Long teacherId);

    Optional<TeacherLeave> findByIdAndTeacherId(Long id, Long teacherId);
}
