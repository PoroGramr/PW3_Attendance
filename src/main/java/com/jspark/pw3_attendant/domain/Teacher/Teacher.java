package com.jspark.pw3_attendant.domain.Teacher;

import com.jspark.pw3_attendant.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.Where;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "teacher")
@SQLDelete(sql = "UPDATE teacher SET deleted_at = CURRENT_TIMESTAMP WHERE id = ?")
@Where(clause = "deleted_at IS NULL")
public class Teacher extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private LocalDate birth;

    private Sex sex;

    private String phone;

    private TeacherType teacherType;

    private String memo;

    @Column(name = "face_image_key", length = 512)
    private String faceImageKey;

    @Column
    private LocalDateTime deletedAt;

    @Column(name = "registered_at")
    private LocalDate registeredAt; // 실제 등록일 (없으면 생성일을 등록일로 본다)

    public void setRegisteredAt(LocalDate registeredAt) {
        this.registeredAt = registeredAt;
    }

    public LocalDate getEffectiveRegisteredAt() {
        if (registeredAt != null) {
            return registeredAt;
        }
        return getCreatedAt() == null ? null : getCreatedAt().toLocalDate();
    }

    public void setFaceImageKey(String faceImageKey) {
        this.faceImageKey = faceImageKey;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setBirth(LocalDate birth) {
        this.birth = birth;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public void setSex(Sex sex) {
        this.sex = sex;
    }

    public void setTeacherType(TeacherType teacherType) {
        this.teacherType = teacherType;
    }

    public void setMemo(String memo) {
        this.memo = memo;
    }

    public enum Sex {
        MAN, WOMAN
    }

    public enum TeacherType {
        PASTOR, TEACHER, HELPER,
    }

}
