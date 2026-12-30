package com.jspark.pw3_attendant.service.Teacher;

import com.jspark.pw3_attendant.domain.Teacher.Teacher;
import com.jspark.pw3_attendant.domain.Teacher.TeacherLeave;
import com.jspark.pw3_attendant.domain.TeacherClass.TeacherClass;
import com.jspark.pw3_attendant.repository.Teacher.TeacherLeaveRepository;
import com.jspark.pw3_attendant.repository.Teacher.TeacherRepository;
import com.jspark.pw3_attendant.repository.TeacherClass.TeacherClassRepository;
import com.jspark.pw3_attendant.repository.TeacherClass.TeacherClassRepository.TeacherClassRoom;
import com.jspark.pw3_attendant.service.ClassRoom.dto.ClassRoomResponse;
import com.jspark.pw3_attendant.service.Teacher.dto.TeacherRequest;
import com.jspark.pw3_attendant.service.Teacher.dto.TeacherResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeacherService {

    private final TeacherRepository teacherRepository;
    private final TeacherClassRepository teacherClassRepository;
    private final TeacherLeaveRepository teacherLeaveRepository;

    public TeacherResponse findById(Long teacherId) {
        Teacher teacher = teacherRepository.findByIdAndDeletedAtIsNull(teacherId)
                .orElseThrow(() -> new IllegalArgumentException("선생님을 찾을 수 없습니다."));

        Map<Integer, List<ClassRoomResponse>> classesByYear = teacherClassRepository.findAllByTeacher(teacher).stream()
                .collect(Collectors.groupingBy(
                        TeacherClass::getSchoolYear,
                        Collectors.mapping(tc -> ClassRoomResponse.from(tc.getClassRoom()), Collectors.toList())));
        TeacherLeave currentLeave = teacherLeaveRepository.findAllByTeacherIdOrderByStartDateDesc(teacherId).stream()
                .filter(leave -> leave.isOnLeave(LocalDate.now()))
                .findFirst()
                .orElse(null);

        return TeacherResponse.from(teacher, classesByYear, currentLeave);
    }

    /** date가 있으면 그 날짜의 명단(이후 삭제된 선생님 포함), 없으면 현재 선생님 전체를 조회한다. */
    public List<TeacherResponse> findAll(LocalDate date) {
        // 1. 선생님 조회
        List<Teacher> teachers = date != null
                ? teacherRepository.findRosterOn(date)
                : teacherRepository.findAllByDeletedAtIsNull();

        if (teachers.isEmpty()) {
            return List.of();
        }

        // 2. 모든 담당 반을 한 번에 조회 (N+1 방지)
        List<TeacherClassRoom> allTeacherClasses = teacherClassRepository.findAllTeacherClassRooms();

        // 3. teacherId로 그룹핑
        Map<Long, Map<Integer, List<ClassRoomResponse>>> teacherClassMap = allTeacherClasses.stream()
                .collect(Collectors.groupingBy(
                        TeacherClassRoom::getTeacherId,
                        Collectors.groupingBy(
                                TeacherClassRoom::getSchoolYear,
                                Collectors.mapping(tc -> ClassRoomResponse.from(tc.getClassRoom()),
                                        Collectors.toList()))));

        // 4. 기준일에 휴직 중인 선생님 (기간이 겹칠 수 없어 한 명당 최대 하나)
        LocalDate baseDate = date != null ? date : LocalDate.now();
        Map<Long, TeacherLeave> leaveByTeacherId = teacherLeaveRepository.findAll().stream()
                .filter(leave -> leave.isOnLeave(baseDate))
                .collect(Collectors.toMap(TeacherLeave::getTeacherId, leave -> leave, (first, second) -> first));

        // 5. 선생님별로 반 정보와 휴직 매핑
        return teachers.stream()
                .map(teacher -> {
                    Map<Integer, List<ClassRoomResponse>> classesByYear = teacherClassMap
                            .getOrDefault(teacher.getId(), Map.of());
                    return TeacherResponse.from(teacher, classesByYear, leaveByTeacherId.get(teacher.getId()));
                })
                .collect(Collectors.toList());
    }

    @Transactional
    public Teacher save(TeacherRequest request) {
        Teacher teacher = new Teacher();
        teacher.setName(request.getName());
        teacher.setBirth(request.getBirth());
        teacher.setPhone(request.getPhone());
        teacher.setSex(request.getSex());
        teacher.setTeacherType(request.getTeacherType());
        teacher.setMemo(request.getMemo());
        teacher.setRegisteredAt(request.getRegisteredAt() != null ? request.getRegisteredAt() : LocalDate.now());
        return teacherRepository.save(teacher);
    }

    @Transactional
    public Teacher updateTeacher(Long id, TeacherRequest request) {
        Teacher teacher = teacherRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new RuntimeException("선생님을 찾을 수 없습니다."));

        teacher.setName(request.getName());
        teacher.setBirth(request.getBirth());
        teacher.setPhone(request.getPhone());
        teacher.setSex(request.getSex());
        teacher.setTeacherType(request.getTeacherType());
        teacher.setMemo(request.getMemo());
        if (request.getRegisteredAt() != null) {
            teacher.setRegisteredAt(request.getRegisteredAt());
        }

        return teacherRepository.save(teacher);
    }

    @Transactional
    public void deleteById(Long id) {
        teacherRepository.deleteById(id);
    }
}
