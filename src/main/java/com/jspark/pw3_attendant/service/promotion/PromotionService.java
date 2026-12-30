package com.jspark.pw3_attendant.service.promotion;

import com.jspark.pw3_attendant.common.exception.ApiException;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import com.jspark.pw3_attendant.repository.ClassRoom.ClassRoomRepository;
import com.jspark.pw3_attendant.repository.StudentClass.StudentClassRepository;
import com.jspark.pw3_attendant.service.promotion.dto.PromotionDto;
import com.jspark.pw3_attendant.service.promotion.dto.PromotionRequestDto;
import com.jspark.pw3_attendant.service.promotion.dto.YearPromotionRequest;
import com.jspark.pw3_attendant.service.promotion.dto.YearPromotionResponse;
import com.jspark.pw3_attendant.service.promotion.dto.YearPromotionResponse.ClassPromotion;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PromotionService {

    private final StudentClassRepository studentClassRepository;
    private final ClassRoomRepository classRoomRepository;

    @Transactional
    public void promoteStudents(PromotionRequestDto request) {
        for (PromotionDto promotion : request.getPromotions()) {
            List<StudentClass> studentsToPromote = studentClassRepository.findAllByClassRoomIdAndSchoolYear(
                promotion.getFromClassRoomId(), request.getFromYear());

            for (StudentClass studentClass : studentsToPromote) {
                StudentClass newStudentClass = new StudentClass();
                newStudentClass.setStudent(studentClass.getStudent());
                newStudentClass.setClassRoom(classRoomRepository.findById(promotion.getToClassRoomId())
                    .orElseThrow(() -> new IllegalArgumentException("Target class room not found")));
                newStudentClass.setSchoolYear(request.getToYear());

                // 한 학생은 학년도당 한 반에만 속하므로 이미 배정된 학생은 건너뛴다
                if (!studentClassRepository.existsByStudentAndSchoolYear(
                    newStudentClass.getStudent(), newStudentClass.getSchoolYear())) {
                    studentClassRepository.save(newStudentClass);
                }
            }
        }
    }

    /**
     * 학년도 전체 진급: 학년 +1(반 번호 유지), 중3은 고1로, 고3은 졸업.
     * 올라갈 반이 없으면 만들고, 삭제/졸업 학생과 이미 배정된 학생은 건너뛴다.
     */
    @Transactional
    public YearPromotionResponse promoteYear(YearPromotionRequest request) {
        int currentYear = LocalDate.now().getYear();
        // 지난 학년도나 미래 학년도를 잘못 넣어 엉뚱한 학생이 졸업 처리되는 것을 막는다
        if (request.fromYear() == null || request.fromYear() < currentYear - 1 || request.fromYear() > currentYear) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PROMOTION_YEAR",
                "fromYear는 " + (currentYear - 1) + " 또는 " + currentYear + "만 가능합니다.");
        }
        int fromYear = request.fromYear();
        int toYear = fromYear + 1;
        boolean dryRun = request.isDryRun();

        Map<String, ClassRoom> classRoomByName = classRoomRepository.findAllForUpdate().stream()
            .collect(Collectors.toMap(ClassRoom::getName, Function.identity(), (first, second) -> first));
        Set<Long> assignedStudentIds = studentClassRepository.findAllBySchoolYear(toYear).stream()
            .map(sc -> sc.getStudent().getId())
            .collect(Collectors.toSet());

        TreeMap<ClassRoom, List<Student>> studentsByClassRoom = new TreeMap<>();
        int alreadyAssigned = 0;
        for (StudentClass studentClass : studentClassRepository.findAllBySchoolYear(fromYear)) {
            Student student = studentClass.getStudent();
            if (student.getDeletedAt() != null || Boolean.TRUE.equals(student.getIsGraduated())) {
                continue;
            }
            if (!assignedStudentIds.add(student.getId())) {
                alreadyAssigned++;
                continue;
            }
            studentsByClassRoom.computeIfAbsent(studentClass.getClassRoom(), key -> new ArrayList<>()).add(student);
        }

        int promoted = 0;
        int graduated = 0;
        List<String> createdClassRooms = new ArrayList<>();
        List<ClassPromotion> classes = new ArrayList<>();
        for (Map.Entry<ClassRoom, List<Student>> entry : studentsByClassRoom.entrySet()) {
            ClassRoom from = entry.getKey();
            List<Student> students = entry.getValue();
            if (from.getSchoolType() == ClassRoom.SchoolType.HIGH && from.getGrade() == 3) {
                if (!dryRun) {
                    students.forEach(student -> student.setIsGraduated(true));
                }
                graduated += students.size();
                classes.add(new ClassPromotion(from.getName(), null, students.size()));
                continue;
            }

            ClassRoom next = nextClassRoom(from);
            ClassRoom to = classRoomByName.get(next.getName());
            if (to == null) {
                to = dryRun ? next : classRoomRepository.save(next);
                classRoomByName.put(to.getName(), to);
                createdClassRooms.add(to.getName());
            }
            if (!dryRun) {
                for (Student student : students) {
                    StudentClass studentClass = new StudentClass();
                    studentClass.setStudent(student);
                    studentClass.setClassRoom(to);
                    studentClass.setSchoolYear(toYear);
                    studentClassRepository.save(studentClass);
                }
            }
            promoted += students.size();
            classes.add(new ClassPromotion(from.getName(), to.getName(), students.size()));
        }
        return new YearPromotionResponse(dryRun, fromYear, toYear, promoted, graduated, alreadyAssigned,
            createdClassRooms, classes);
    }

    private ClassRoom nextClassRoom(ClassRoom from) {
        boolean entersHighSchool = from.getSchoolType() == ClassRoom.SchoolType.MIDDLE && from.getGrade() == 3;
        ClassRoom next = new ClassRoom();
        next.setSchoolType(entersHighSchool ? ClassRoom.SchoolType.HIGH : from.getSchoolType());
        next.setGrade(entersHighSchool ? 1 : from.getGrade() + 1);
        next.setClassNumber(from.getClassNumber());
        return next;
    }
}
