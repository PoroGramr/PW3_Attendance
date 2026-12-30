package com.jspark.pw3_attendant.controller;

import com.jspark.pw3_attendant.service.Teacher.TeacherLeaveService;
import com.jspark.pw3_attendant.service.Teacher.dto.TeacherLeaveRequest;
import com.jspark.pw3_attendant.service.Teacher.dto.TeacherLeaveResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/teacher/{teacherId}/leaves")
public class TeacherLeaveController {

    private final TeacherLeaveService teacherLeaveService;

    @GetMapping
    @Operation(summary = "선생님 휴직 기록 조회 (최근 순)")
    public List<TeacherLeaveResponse> getLeaves(@PathVariable Long teacherId) {
        return teacherLeaveService.findAll(teacherId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "선생님 휴직 등록 (returnDate가 없으면 복귀 미정)")
    public TeacherLeaveResponse createLeave(@PathVariable Long teacherId,
        @Valid @RequestBody TeacherLeaveRequest request) {
        return teacherLeaveService.create(teacherId, request);
    }

    @PutMapping("/{leaveId}")
    @Operation(summary = "선생님 휴직 수정 및 복귀 처리")
    public TeacherLeaveResponse updateLeave(@PathVariable Long teacherId, @PathVariable Long leaveId,
        @Valid @RequestBody TeacherLeaveRequest request) {
        return teacherLeaveService.update(teacherId, leaveId, request);
    }

    @DeleteMapping("/{leaveId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "잘못 등록한 휴직 기록 삭제")
    public void deleteLeave(@PathVariable Long teacherId, @PathVariable Long leaveId) {
        teacherLeaveService.delete(teacherId, leaveId);
    }
}
