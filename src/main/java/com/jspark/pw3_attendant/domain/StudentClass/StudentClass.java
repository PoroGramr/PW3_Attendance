package com.jspark.pw3_attendant.domain.StudentClass;

import com.jspark.pw3_attendant.domain.Attendance.Attendance;
import com.jspark.pw3_attendant.domain.BaseEntity;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.Student.Student;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDate;

@Entity
@Getter
@NoArgsConstructor
@Table(name = "student_class")
public class StudentClass extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_room_id", nullable = false)
    private ClassRoom classRoom;

    @Column(nullable = false)
    private Integer schoolYear; // 학년도 (ex. 2025)

    /**
     * 해당 날짜의 명단에 포함되는지 여부.
     * 등록 전이라도 그날 실제 출석 기록이 있으면 포함한다.
     */
    public boolean isOnRoster(LocalDate date, Attendance attendance) {
        return student.isRegisteredOn(date)
            || (attendance != null && attendance.getStatus() != Attendance.AttendanceStatus.UNCHECKED);
    }

    public void setId(Long id) {
        this.id = id;
    }

    public void setStudent(Student student) {
        this.student = student;
    }

    public void setClassRoom(ClassRoom classRoom) {
        this.classRoom = classRoom;
    }

    public void setSchoolYear(Integer schoolYear) {
        this.schoolYear = schoolYear;
    }
}

