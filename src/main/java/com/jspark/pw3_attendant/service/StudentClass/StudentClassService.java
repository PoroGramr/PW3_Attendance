package com.jspark.pw3_attendant.service.StudentClass;


import com.jspark.pw3_attendant.common.exception.ApiException;
import com.jspark.pw3_attendant.domain.Attendance.Attendance;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import com.jspark.pw3_attendant.domain.Teacher.Teacher;
import com.jspark.pw3_attendant.domain.TeacherClass.TeacherClass;
import com.jspark.pw3_attendant.repository.Attendance.AttendanceRepository;
import com.jspark.pw3_attendant.repository.ClassRoom.ClassRoomRepository;
import com.jspark.pw3_attendant.repository.Student.StudentRepository;
import com.jspark.pw3_attendant.repository.StudentClass.StudentClassRepository;
import com.jspark.pw3_attendant.repository.TeacherClass.TeacherClassRepository;
import com.jspark.pw3_attendant.service.Attendance.AttendanceHistory;
import com.jspark.pw3_attendant.service.Attendance.AttendanceHistoryLoader;
import com.jspark.pw3_attendant.service.ClassRoom.dto.ClassRoomTeacherResponse;
import com.jspark.pw3_attendant.service.Student.StudentService;
import com.jspark.pw3_attendant.service.Student.dto.StudentResponse;
import com.jspark.pw3_attendant.service.StudentClass.dto.ClassRoomIdStudentsResponse;
import com.jspark.pw3_attendant.service.StudentClass.dto.StudentClassRequest;
import com.jspark.pw3_attendant.service.StudentClass.dto.StudentClassSummaryResponse;
import com.jspark.pw3_attendant.service.StudentClass.dto.StudentSummaryResponse;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StudentClassService {

    private final StudentClassRepository studentClassRepository;
    private final StudentRepository studentRepository;
    private final ClassRoomRepository classRoomRepository;
    private final TeacherClassRepository teacherClassRepository;
    private final StudentService studentService;
    private final AttendanceRepository attendanceRepository;
    private final AttendanceHistoryLoader attendanceHistoryLoader;

    @Transactional
    public StudentClass save(StudentClassRequest request) {
        Student student = studentRepository.findById(request.getStudentId())
            .orElseThrow(() -> new IllegalArgumentException("학생을 찾을 수 없습니다."));
        ClassRoom classRoom = classRoomRepository.findById(request.getClassRoomId())
            .orElseThrow(() -> new IllegalArgumentException("반을 찾을 수 없습니다."));

        if (studentClassRepository.existsByStudentAndSchoolYear(student, request.getSchoolYear())) {
            throw new ApiException(HttpStatus.CONFLICT, "STUDENT_ALREADY_ASSIGNED",
                "이미 해당 학년도에 반이 배정된 학생입니다. 반 변경 기능을 사용해 주세요.");
        }

        StudentClass studentClass = new StudentClass();
        studentClass.setStudent(student);
        studentClass.setClassRoom(classRoom);
        studentClass.setSchoolYear(request.getSchoolYear());

        return studentClassRepository.save(studentClass);
    }

    /** 기존 배정의 반만 바꾼다. studentClassId와 출석 기록은 그대로 유지된다. */
    @Transactional
    public StudentClass changeClassRoom(StudentClassRequest request) {
        StudentClass studentClass = studentClassRepository
            .findByStudentIdAndSchoolYear(request.getStudentId(), request.getSchoolYear())
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "STUDENT_CLASS_NOT_FOUND",
                "해당 학년도에 배정된 반이 없는 학생입니다."));
        ClassRoom classRoom = classRoomRepository.findById(request.getClassRoomId())
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CLASS_ROOM_NOT_FOUND", "반을 찾을 수 없습니다."));
        studentClass.setClassRoom(classRoom);
        return studentClass;
    }

    /** date가 있으면 그 날짜의 명단만 남긴다. 없으면 전체를 그대로 반환한다. */
    private List<StudentClass> filterRoster(List<StudentClass> studentClasses, LocalDate date) {
        if (date == null) {
            return studentClasses;
        }
        Map<Long, Attendance> attendanceByStudentClassId = attendanceRepository
            .findAllByStudentClassInAndDate(studentClasses, date).stream()
            .collect(Collectors.toMap(att -> att.getStudentClass().getId(), att -> att));
        return studentClasses.stream()
            .filter(sc -> sc.isOnRoster(date, attendanceByStudentClassId.get(sc.getId())))
            .toList();
    }

    public List<StudentSummaryResponse> findStudentsByClassRoomAndYear(Long classRoomId, Integer schoolYear, LocalDate date) {
        List<StudentClass> studentClasses = filterRoster(
            studentClassRepository.findAllByClassRoomIdAndSchoolYear(classRoomId, schoolYear), date);

        return studentClasses.stream()
            .map(sc -> StudentSummaryResponse.from(sc.getStudent()))
            .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<ClassRoomIdStudentsResponse> findAllStudentsGroupedByClassRoom(Integer schoolYear, LocalDate date) {
        // 1) year 에 해당하는 매핑 전부 로드
        List<StudentClass> studentClasses = studentClassRepository.findAllBySchoolYear(schoolYear);

        // 2) 반별로 그룹핑
        Map<ClassRoom, List<StudentClass>> byRoom =
            studentClasses.stream()
                .collect(Collectors.groupingBy(StudentClass::getClassRoom));
        // 그날 명단이 비어도 반 자체는 응답에 남도록 그룹핑 후에 거른다
        Set<Long> rosterIds = filterRoster(studentClasses, date).stream()
            .map(StudentClass::getId)
            .collect(Collectors.toSet());
        LocalDate baseDate = date != null ? date : LocalDate.now();
        AttendanceHistory history = attendanceHistoryLoader.loadUntil(baseDate);

        // 3) N+1 해결을 위해 선생님 정보 한번에 로드
        List<ClassRoom> classRooms = byRoom.keySet().stream().toList();
        List<TeacherClass> teacherClasses = teacherClassRepository.findAllBySchoolYearAndClassRoomIn(schoolYear, classRooms);

        Map<Long, Teacher> teacherByClassRoomId = teacherClasses.stream()
            .filter(tc -> tc.getTeacher().getDeletedAt() == null)
            .collect(Collectors.toMap(
                tc -> tc.getClassRoom().getId(),
                TeacherClass::getTeacher
            ));

        // 4) DTO 변환
        return byRoom.entrySet().stream()
            .map(entry -> {
                ClassRoom room = entry.getKey();
                List<StudentClassSummaryResponse> students = entry.getValue().stream()
                    .filter(sc -> rosterIds.contains(sc.getId()))
                    .map(sc -> StudentClassSummaryResponse.from(sc, history, baseDate))
                    .collect(Collectors.toList());

                // Find teacher for the classroom and year
                String teacherName = Optional.ofNullable(teacherByClassRoomId.get(room.getId()))
                    .map(Teacher::getName)
                    .orElse(null);

                return new ClassRoomIdStudentsResponse(
                    room.getId(),
                    room.getSchoolType().name(),
                    room.getGrade(),
                    room.getClassNumber(),
                    teacherName,
                    students
                );
            })
            // 반 정렬 (학년→반 번호)
            .sorted(Comparator
                .comparing(ClassRoomIdStudentsResponse::getGrade)
                .thenComparing(ClassRoomIdStudentsResponse::getClassNumber))
            .collect(Collectors.toList());
    }

    public List<StudentResponse> findStudentsByClassAndYear(Long classRoomId, Integer schoolYear, LocalDate date) {
        // TODO: This method causes N+1 queries. Consider optimizing if performance becomes an issue.
        return filterRoster(studentClassRepository.findAllByClassRoom_IdAndSchoolYear(classRoomId, schoolYear), date)
            .stream()
            .map(sc -> studentService.findById(sc.getStudent().getId()))
            .collect(Collectors.toList());
    }

    /** 해당 학년도에 개설된 반들을 중복 제거 후 DTO로 반환 */
    public List<ClassRoomTeacherResponse> findClassRoomsByYear(Integer schoolYear) {
        List<ClassRoom> classRoomsFromStudents = studentClassRepository.findAllBySchoolYear(schoolYear).stream()
            .map(StudentClass::getClassRoom)
            .collect(Collectors.toList());

        List<ClassRoom> classRoomsFromTeachers = teacherClassRepository.findAllBySchoolYear(schoolYear).stream()
            .map(TeacherClass::getClassRoom)
            .collect(Collectors.toList());

        List<ClassRoom> classRooms = Stream.concat(classRoomsFromStudents.stream(), classRoomsFromTeachers.stream())
            .distinct()
            .collect(Collectors.toList());

        return classRooms.stream()
            .map(classRoom -> {
                Optional<TeacherClass> teacherClassOpt = teacherClassRepository.findByClassRoomIdAndSchoolYear(classRoom.getId(), schoolYear);
                Teacher teacher = teacherClassOpt.map(TeacherClass::getTeacher)
                    .filter(t -> t.getDeletedAt() == null)
                    .orElse(null);
                return new ClassRoomTeacherResponse(classRoom, teacher);
            })
            .collect(Collectors.toList());
    }


    public List<StudentResponse> findStudentsWithClassInfo(Integer schoolYear) {
        // TODO: This method causes N+1 queries. Consider optimizing if performance becomes an issue.
        return studentClassRepository.findAllBySchoolYear(schoolYear).stream()
            .map(studentClass -> studentService.findById(studentClass.getStudent().getId()))
            .collect(Collectors.toList());
    }


}
