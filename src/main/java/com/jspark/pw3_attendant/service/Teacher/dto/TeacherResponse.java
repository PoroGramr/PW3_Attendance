package com.jspark.pw3_attendant.service.Teacher.dto;


import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateSerializer;
import com.jspark.pw3_attendant.domain.Teacher.Teacher;
import com.jspark.pw3_attendant.domain.Teacher.Teacher.Sex;
import com.jspark.pw3_attendant.domain.Teacher.Teacher.TeacherType;
import com.jspark.pw3_attendant.domain.Teacher.TeacherLeave;
import com.jspark.pw3_attendant.service.ClassRoom.dto.ClassRoomResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class TeacherResponse {

    private Long id;
    private String name;
    @JsonSerialize(using = LocalDateSerializer.class)
    @JsonDeserialize(using = LocalDateDeserializer.class)
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate birth;
    private Sex sex;
    private String phone;
    private TeacherType teacherType;
    private String memo;
    private boolean hasFaceImage;
    private LocalDateTime deletedAt;
    private Map<Integer, List<ClassRoomResponse>> classesByYear;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate registeredAt;
    private TeacherLeaveResponse currentLeave; // 조회 날짜(없으면 오늘)에 휴직 중일 때만 값이 있다


    public static TeacherResponse from(Teacher teacher, Map<Integer, List<ClassRoomResponse>> classesByYear) {
        return from(teacher, classesByYear, null);
    }

    public static TeacherResponse from(Teacher teacher, Map<Integer, List<ClassRoomResponse>> classesByYear,
        TeacherLeave currentLeave) {
        return new TeacherResponse(
            teacher.getId(),
            teacher.getName(),
            teacher.getBirth(),
            teacher.getSex(),
            teacher.getPhone(),
            teacher.getTeacherType(),
            teacher.getMemo(),
            teacher.getFaceImageKey() != null && !teacher.getFaceImageKey().isBlank(),
            teacher.getDeletedAt(),
            classesByYear,
            teacher.getEffectiveRegisteredAt(),
            currentLeave == null ? null : TeacherLeaveResponse.from(currentLeave)
        );
    }

    public static TeacherResponse from(Teacher teacher) {
        return new TeacherResponse(
            teacher.getId(),
            teacher.getName(),
            teacher.getBirth(),
            teacher.getSex(),
            teacher.getPhone(),
            teacher.getTeacherType(),
            teacher.getMemo(),
            teacher.getFaceImageKey() != null && !teacher.getFaceImageKey().isBlank(),
            teacher.getDeletedAt(),
            null, // 담당 반 정보는 포함하지 않음
            teacher.getEffectiveRegisteredAt(),
            null
        );
    }
}
