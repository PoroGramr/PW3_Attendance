package com.jspark.pw3_attendant.controller;

import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import com.jspark.pw3_attendant.service.ClassRoom.dto.ClassRoomTeacherResponse;
import com.jspark.pw3_attendant.service.Student.dto.StudentResponse;
import com.jspark.pw3_attendant.service.StudentClass.StudentClassService;
import com.jspark.pw3_attendant.service.StudentClass.dto.ClassRoomIdStudentsResponse;
import com.jspark.pw3_attendant.service.StudentClass.dto.StudentClassRequest;
import com.jspark.pw3_attendant.service.StudentClass.dto.StudentClassResponse;
import com.jspark.pw3_attendant.service.StudentClass.dto.StudentSummaryResponse;
import com.jspark.pw3_attendant.service.promotion.PromotionService;
import com.jspark.pw3_attendant.service.promotion.dto.PromotionRequestDto;
import com.jspark.pw3_attendant.service.promotion.dto.YearPromotionRequest;
import com.jspark.pw3_attendant.service.promotion.dto.YearPromotionResponse;
import io.swagger.v3.oas.annotations.Operation;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/student-classes")
public class StudentClassController {

    private final StudentClassService studentClassService;
    private final PromotionService promotionService;

    @PostMapping
    @Operation(summary = "특정 학년도에 특정 학생을 반에 배정")
    public StudentClassResponse createStudentClass(@RequestBody StudentClassRequest request) {
        StudentClass studentClass = studentClassService.save(request);
        return StudentClassResponse.from(studentClass);
    }

    @PutMapping
    @Operation(summary = "특정 학년도 학생의 반 변경 (출석 기록 유지)")
    public StudentClassResponse changeClassRoom(@RequestBody StudentClassRequest request) {
        return StudentClassResponse.from(studentClassService.changeClassRoom(request));
    }

    @PostMapping("/promote")
    @Operation(summary = "학생들 일괄 진급 처리")
    public ResponseEntity<Void> promoteStudents(@RequestBody PromotionRequestDto request) {
        promotionService.promoteStudents(request);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/promote-year")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    @Operation(summary = "학년도 전체 진급 (반 생성 + 진급 + 고3 졸업)",
        description = "dryRun을 생략하면 미리보기만 한다. 실제 반영은 dryRun=false")
    public YearPromotionResponse promoteYear(@RequestBody YearPromotionRequest request) {
        return promotionService.promoteYear(request);
    }

    @GetMapping("/classroom/{classRoomId}")
    @Operation(summary = "특정 학년도에 특정 반의 학생 리스트 조회")
    public List<StudentSummaryResponse> getStudentsByClassRoomAndYear(
        @PathVariable Long classRoomId,
        @RequestParam Integer schoolYear,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return studentClassService.findStudentsByClassRoomAndYear(classRoomId, schoolYear, date);
    }


    @Operation(summary = "특정 학년도에 존재하는 반 + 학생들 리스트")
    @GetMapping("/school-year/{schoolYear}")
    public List<ClassRoomIdStudentsResponse> getStudentsGroupedByClassRoom(
        @PathVariable Integer schoolYear,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return studentClassService.findAllStudentsGroupedByClassRoom(schoolYear, date);
    }

    @GetMapping("/class/{classRoomId}/year/{schoolYear}")
    @Operation(summary = "해당 학년도 존재하는 특정 반 학생들 리스트")
    public ResponseEntity<List<StudentResponse>> getStudentsByClassAndYear(
        @PathVariable Long classRoomId,
        @PathVariable Integer schoolYear,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        List<StudentResponse> students = studentClassService.findStudentsByClassAndYear(classRoomId, schoolYear, date);
        return ResponseEntity.ok(students);
    }

    @GetMapping("/year/{schoolYear}/class-rooms")
    @Operation(summary = "해당 학년도 존재하는 반 리스트")
    public ResponseEntity<List<ClassRoomTeacherResponse>> getClassRoomsByYear(
        @PathVariable Integer schoolYear
    ) {
        List<ClassRoomTeacherResponse> rooms = studentClassService.findClassRoomsByYear(schoolYear);
        return ResponseEntity.ok(rooms);
    }

}
