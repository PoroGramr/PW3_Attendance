package com.jspark.pw3_attendant.service.Teacher;

import com.jspark.pw3_attendant.common.exception.ApiException;
import com.jspark.pw3_attendant.domain.Teacher.TeacherLeave;
import com.jspark.pw3_attendant.repository.Teacher.TeacherLeaveRepository;
import com.jspark.pw3_attendant.repository.Teacher.TeacherRepository;
import com.jspark.pw3_attendant.service.Teacher.dto.TeacherLeaveRequest;
import com.jspark.pw3_attendant.service.Teacher.dto.TeacherLeaveResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeacherLeaveService {

    private final TeacherLeaveRepository teacherLeaveRepository;
    private final TeacherRepository teacherRepository;

    public List<TeacherLeaveResponse> findAll(Long teacherId) {
        requireTeacher(teacherId);
        return teacherLeaveRepository.findAllByTeacherIdOrderByStartDateDesc(teacherId).stream()
            .map(TeacherLeaveResponse::from)
            .toList();
    }

    @Transactional
    public TeacherLeaveResponse create(Long teacherId, TeacherLeaveRequest request) {
        requireTeacher(teacherId);
        return save(new TeacherLeave(teacherId), request);
    }

    @Transactional
    public TeacherLeaveResponse update(Long teacherId, Long leaveId, TeacherLeaveRequest request) {
        return save(findLeave(teacherId, leaveId), request);
    }

    @Transactional
    public void delete(Long teacherId, Long leaveId) {
        teacherLeaveRepository.delete(findLeave(teacherId, leaveId));
    }

    private TeacherLeaveResponse save(TeacherLeave leave, TeacherLeaveRequest request) {
        if (request.returnDate() != null && !request.returnDate().isAfter(request.startDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LEAVE_PERIOD",
                "복귀일은 휴직 시작일보다 뒤여야 합니다.");
        }
        boolean overlapped = teacherLeaveRepository.findAllByTeacherIdOrderByStartDateDesc(leave.getTeacherId()).stream()
            .filter(other -> !other.getId().equals(leave.getId()))
            .anyMatch(other -> other.overlaps(request.startDate(), request.returnDate()));
        if (overlapped) {
            throw new ApiException(HttpStatus.CONFLICT, "TEACHER_LEAVE_OVERLAPPED",
                "이미 등록된 휴직 기간과 겹칩니다.");
        }
        leave.update(request.startDate(), request.returnDate(), request.reason(), request.memo());
        return TeacherLeaveResponse.from(teacherLeaveRepository.save(leave));
    }

    private TeacherLeave findLeave(Long teacherId, Long leaveId) {
        requireTeacher(teacherId);
        return teacherLeaveRepository.findByIdAndTeacherId(leaveId, teacherId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TEACHER_LEAVE_NOT_FOUND",
                "휴직 기록을 찾을 수 없습니다."));
    }

    private void requireTeacher(Long teacherId) {
        if (teacherRepository.findByIdAndDeletedAtIsNull(teacherId).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "TEACHER_NOT_FOUND", "선생님을 찾을 수 없습니다.");
        }
    }
}
