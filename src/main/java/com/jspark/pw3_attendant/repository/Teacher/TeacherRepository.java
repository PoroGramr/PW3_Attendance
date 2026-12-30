package com.jspark.pw3_attendant.repository.Teacher;

import com.jspark.pw3_attendant.domain.Teacher.Teacher;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface TeacherRepository extends JpaRepository<Teacher, Long> {

    Optional<Teacher> findByIdAndDeletedAtIsNull(Long id);

    List<Teacher> findAllByDeletedAtIsNull();

    /**
     * 특정 날짜의 교사 명단: 그날까지 등록했고 아직 삭제되지 않은 교사 + 그날 출석한 교사.
     * 이후 삭제된 교사도 읽어야 해서 @Where가 적용되지 않는 네이티브 쿼리를 쓴다.
     */
    @Query(nativeQuery = true, value = """
            SELECT t.* FROM teacher t
            WHERE (COALESCE(t.registered_at, CAST(t.created_at AS DATE)) <= :date
                   AND (t.deleted_at IS NULL OR CAST(t.deleted_at AS DATE) > :date))
               OR EXISTS (SELECT 1 FROM attendance_teacher a
                          WHERE a.teacher_id = t.id AND a.date = :date AND a.status IN ('ATTEND', 'LATE'))
            ORDER BY t.name, t.id
            """)
    List<Teacher> findRosterOn(@Param("date") LocalDate date);

    @Query("SELECT t FROM Teacher t WHERE MONTH(t.birth) = :month AND t.deletedAt IS NULL ORDER BY DAY(t.birth)")
    List<Teacher> findByBirthMonth(@Param("month") int month);
}
