package com.jspark.pw3_attendant.domain.Teacher;

import com.jspark.pw3_attendant.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 교사 휴직 기간. 휴직 중에 삭제된 교사도 조회할 수 있도록 교사는 ID로만 참조한다. */
@Entity
@Getter
@NoArgsConstructor
@Table(name = "teacher_leave", uniqueConstraints = @UniqueConstraint(
    name = "uk_teacher_leave_start", columnNames = {"teacher_id", "start_date"}))
public class TeacherLeave extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "teacher_id", nullable = false, updatable = false)
    private Long teacherId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "return_date")
    private LocalDate returnDate; // 다시 나오는 첫날 (없으면 복귀 미정)

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Reason reason;

    private String memo;

    public TeacherLeave(Long teacherId) {
        this.teacherId = teacherId;
    }

    public void update(LocalDate startDate, LocalDate returnDate, Reason reason, String memo) {
        this.startDate = startDate;
        this.returnDate = returnDate;
        this.reason = reason;
        this.memo = memo;
    }

    public boolean isOnLeave(LocalDate date) {
        return !startDate.isAfter(date) && (returnDate == null || returnDate.isAfter(date));
    }

    public boolean overlaps(LocalDate otherStart, LocalDate otherReturn) {
        return (otherReturn == null || startDate.isBefore(otherReturn))
            && (returnDate == null || otherStart.isBefore(returnDate));
    }

    public enum Reason {
        MILITARY, STUDY_ABROAD, OTHER
    }
}
