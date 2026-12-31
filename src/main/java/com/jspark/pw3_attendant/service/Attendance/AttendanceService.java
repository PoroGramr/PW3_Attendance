package com.jspark.pw3_attendant.service.Attendance;

import com.jspark.pw3_attendant.common.exception.ApiException;
import com.jspark.pw3_attendant.domain.Attendance.Attendance;
import com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus;
import com.jspark.pw3_attendant.domain.Attendance.AttendanceTeacher;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;

import com.jspark.pw3_attendant.domain.Teacher.Teacher;
import com.jspark.pw3_attendant.domain.TeacherClass.TeacherClass;
import com.jspark.pw3_attendant.domain.student_qr.StudentQr;
import com.jspark.pw3_attendant.repository.Attendance.AttendanceRepository;
import com.jspark.pw3_attendant.repository.Attendance.AttendanceTeacherRepository;
import com.jspark.pw3_attendant.repository.ClassRoom.ClassRoomRepository;
import com.jspark.pw3_attendant.repository.StudentClass.StudentClassRepository;
import com.jspark.pw3_attendant.repository.Teacher.TeacherRepository;
import com.jspark.pw3_attendant.repository.TeacherClass.TeacherClassRepository;
import com.jspark.pw3_attendant.repository.student_qr.StudentQrRepository;
import com.jspark.pw3_attendant.service.Attendance.dto.*;

import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceService {

        private final AttendanceRepository attendanceRepository;
        private final StudentClassRepository studentClassRepository;
        private final TeacherClassRepository teacherClassRepository;
        private final StudentQrRepository studentQrRepository;
        private final ClassRoomRepository classRoomRepository;
        private final TeacherRepository teacherRepository;
        private final AttendanceTeacherRepository attendanceTeacherRepository;
        private final SimpMessagingTemplate messagingTemplate;
        private final AttendanceHistoryLoader attendanceHistoryLoader;

        public String getDailyAttendanceReport(LocalDate date) {
                // 1. 총 출석 학생 수 계산
                List<Attendance.AttendanceStatus> studentStatuses = Arrays.asList(Attendance.AttendanceStatus.ATTEND,
                                Attendance.AttendanceStatus.LATE);
                long totalAttendedStudents = attendanceRepository.countByDateAndStatusIn(date, studentStatuses);

                // 2. 총 출석 교사 수 계산
                List<AttendanceTeacher.AttendanceStatus> teacherStatuses = Arrays
                                .asList(AttendanceTeacher.AttendanceStatus.ATTEND,
                                                AttendanceTeacher.AttendanceStatus.LATE);
                long totalAttendedTeachers = attendanceTeacherRepository.countByDateAndStatusIn(date, teacherStatuses);

                // 3. 출석한 학생 이름을 반별로 그룹화 (이후 삭제된 학생 포함)
                Map<Long, List<String>> studentNamesByClassRoomId = attendanceRepository.findAttendedStudentNames(date)
                                .stream()
                                .collect(Collectors.groupingBy(
                                                AttendanceRepository.AttendedStudentName::getClassRoomId,
                                                Collectors.mapping(
                                                                AttendanceRepository.AttendedStudentName::getStudentName,
                                                                Collectors.toList())));
                List<ClassRoom> classRooms = classRoomRepository.findAllById(studentNamesByClassRoomId.keySet()).stream()
                                .sorted()
                                .toList();

                // 4. 반별 담당 교사 이름 (그 날짜의 교사 명단 기준, 이름순)
                Map<Long, Set<Long>> teacherIdsByClassRoomId = teacherClassRepository.findAllTeacherClassRooms().stream()
                                .filter(tc -> tc.getSchoolYear() == date.getYear())
                                .collect(Collectors.groupingBy(tc -> tc.getClassRoom().getId(),
                                                Collectors.mapping(tc -> tc.getTeacherId(), Collectors.toSet())));
                List<Teacher> teacherRoster = teacherRepository.findRosterOn(date);

                // 5. 최종 리포트 문자열 생성
                StringBuilder report = new StringBuilder();
                report.append(date.toString().replace("-", ".")).append("\n");
                report.append("학생: ").append(totalAttendedStudents).append("명\n");
                report.append("선생님 (헬퍼포함): ").append(totalAttendedTeachers).append("명\n");

                classRooms.forEach(classRoom -> {
                        // 학생 이름을 가나다순으로 정렬
                        String studentNames = studentNamesByClassRoomId.get(classRoom.getId()).stream()
                                        .sorted()
                                        .collect(Collectors.joining(", "));

                        Set<Long> teacherIds = teacherIdsByClassRoomId.getOrDefault(classRoom.getId(), Set.of());
                        String teacherNames = teacherRoster.stream()
                                        .filter(teacher -> teacherIds.contains(teacher.getId()))
                                        .map(Teacher::getName)
                                        .collect(Collectors.joining(", "));

                        report.append("\n").append(classRoom.getName());
                        if (!teacherNames.isEmpty()) {
                                report.append(" (").append(teacherNames).append(")");
                        }
                        report.append(": ").append(studentNames);
                });

                return report.toString();
        }

        public DailyAttendanceSummaryResponse getDailyAttendanceSummary(LocalDate date, int schoolYear) {
                // 1. 반별 개인 출석 정보 계산 (N+1 최적화)
                List<ClassRoom> allClassRooms = classRoomRepository.findAll();
                List<StudentClass> allStudentClassesInYear = studentClassRepository.findAllBySchoolYear(schoolYear);
                List<Attendance> allAttendancesInDate = attendanceRepository
                                .findAllByStudentClassInAndDate(allStudentClassesInYear, date);

                Map<Long, List<StudentClass>> studentClassesByRoomId = allStudentClassesInYear.stream()
                                .collect(Collectors.groupingBy(sc -> sc.getClassRoom().getId()));

                Map<Long, Attendance> attendanceByStudentClassId = allAttendancesInDate.stream()
                                .collect(Collectors.toMap(att -> att.getStudentClass().getId(), att -> att));

                List<ClassDetailedAttendanceResponse> classAttendances = allClassRooms.stream()
                                .map(classRoom -> {
                                        List<StudentClass> studentClasses = studentClassesByRoomId.getOrDefault(
                                                        classRoom.getId(),
                                                        Collections.emptyList());

                                        List<StudentAttendanceDetail> studentDetails = studentClasses.stream()
                                                        .filter(sc -> sc.isOnRoster(date,
                                                                        attendanceByStudentClassId.get(sc.getId())))
                                                        .map(sc -> {
                                                                Attendance attendance = attendanceByStudentClassId
                                                                                .get(sc.getId());
                                                                return StudentAttendanceDetail.builder()
                                                                                .studentClassId(sc.getId())
                                                                                .studentId(sc.getStudent().getId())
                                                                                .studentName(sc.getStudent().getName())
                                                                                .status(Optional.ofNullable(attendance)
                                                                                                .map(Attendance::getStatus)
                                                                                                .orElse(null))
                                                                                .updatedAt(Optional
                                                                                                .ofNullable(attendance)
                                                                                                .map(Attendance::getUpdatedAt)
                                                                                                .orElse(null))
                                                                                .build();
                                                        })
                                                        .sorted(Comparator.comparing(
                                                                        StudentAttendanceDetail::getStudentName))
                                                        .collect(Collectors.toList());

                                        return new ClassDetailedAttendanceResponse(classRoom.getId(),
                                                        classRoom.getName(), studentDetails);
                                })
                                .sorted(Comparator.comparing(ClassDetailedAttendanceResponse::getClassRoomName))
                                .collect(Collectors.toList());

                // 2. 교사별 출석 정보 계산 (N+1 최적화)
                Map<Long, AttendanceTeacherRepository.TeacherStatus> teacherStatusById = attendanceTeacherRepository
                                .findStatusesByDate(date).stream()
                                .collect(Collectors.toMap(AttendanceTeacherRepository.TeacherStatus::getTeacherId,
                                                status -> status));

                List<TeacherAttendanceSummary> teacherAttendances = teacherRepository.findRosterOn(date).stream()
                                .map(teacher -> {
                                        AttendanceTeacherRepository.TeacherStatus record = teacherStatusById
                                                        .get(teacher.getId());
                                        return TeacherAttendanceSummary.builder()
                                                        .teacherId(teacher.getId())
                                                        .teacherName(teacher.getName())
                                                        .status(record == null ? null
                                                                        : AttendanceStatus.valueOf(
                                                                                        record.getStatus().name()))
                                                        .updatedAt(record == null ? null : record.getUpdatedAt())
                                                        .build();
                                })
                                .toList();

                // 3. 최종 응답 조합
                return new DailyAttendanceSummaryResponse(date, schoolYear, classAttendances, teacherAttendances);
        }

        @Transactional
        public ScanResponseDto processScan(
                        ScanRequestDto request) {
                String[] parts = request.getQrPayload().split(":");
                if (parts.length != 3 || !"ATT-STU".equals(parts[0])) {
                        return new ScanResponseDto("INVALID_QR");
                }

                Long studentId;
                String qrSecret;
                try {
                        studentId = Long.parseLong(parts[1]);
                        qrSecret = parts[2];
                } catch (NumberFormatException e) {
                        return new ScanResponseDto("INVALID_QR_PAYLOAD");
                }

                // 2. Validate QR Secret
                StudentQr studentQr = studentQrRepository.findByStudentId(studentId)
                                .orElseThrow(() -> new IllegalArgumentException("학생 QR 정보를 찾을 수 없습니다."));

                if (!studentQr.getQrSecret().equals(qrSecret)) {
                        return new ScanResponseDto("INVALID_QR_SECRET");
                }

                // 3. Find a valid StudentClass for the student for the current year
                int schoolYear = java.time.LocalDate.now().getYear();
                StudentClass studentClass = studentClassRepository.findByStudentIdAndSchoolYear(studentId, schoolYear)
                                .orElseThrow(() -> new IllegalArgumentException("해당 학생은 금년에 등록된 반이 없습니다."));

                // 4. Record attendance
                // TODO: Add logic for attendance time validation (e.g., only within class
                // hours).
                boolean created = upsertAttendance(studentClass.getId(), LocalDate.now(), request.getStatus());
                Attendance attendance = attendanceRepository
                                .findByStudentClassIdAndDate(studentClass.getId(), LocalDate.now())
                                .orElseThrow(() -> new IllegalStateException("출석 기록 생성에 실패했습니다."));

                // WebSocket Broadcast
                System.out.println("DEBUG: Broadcasting Student Attendance Update for " + studentQr.getStudent().getName());
                messagingTemplate.convertAndSend("/topic/attendance",
                                new AttendanceUpdateMessage("STUDENT", studentClass.getId(), studentQr.getStudent().getName(),
                                                attendance.getStatus().name(), attendance.getUpdatedAt(), studentId, attendance.getDate()));

                return new ScanResponseDto(created ? "SUCCESS" : "DUPLICATE", studentQr.getStudent(), attendance);
        }

        @Transactional
        public boolean upsertAttendance(Long studentClassId, LocalDate date, AttendanceStatus status) {
                StudentClass sc = studentClassRepository.findById(studentClassId)
                                .orElseThrow(() -> new IllegalArgumentException("학생-반 매핑을 찾을 수 없습니다."));

                // 1) 기존에 있으면 상태만 업데이트
                Optional<Attendance> opt = attendanceRepository.findByStudentClassIdAndDate(studentClassId, date);
                if (opt.isPresent()) {
                        opt.get().setStatus(status);

                        // WebSocket Broadcast
                        System.out.println("DEBUG: Broadcasting Student Attendance Update (Update) for " + sc.getStudent().getName());
                        messagingTemplate.convertAndSend("/topic/attendance",
                                        new AttendanceUpdateMessage("STUDENT", sc.getId(), sc.getStudent().getName(), status.name(),
                                                        opt.get().getUpdatedAt(), sc.getStudent().getId(), date));

                        return false; // 수정
                }

                // 2) 없으면 새로 생성
                Attendance att = new Attendance();
                att.setStudentClass(sc);
                att.setDate(date);
                att.setStatus(status);
                attendanceRepository.save(att);

                // WebSocket Broadcast
                System.out.println("DEBUG: Broadcasting Student Attendance Update (New) for " + sc.getStudent().getName());
                messagingTemplate.convertAndSend("/topic/attendance",
                                new AttendanceUpdateMessage("STUDENT", sc.getId(), sc.getStudent().getName(), status.name(),
                                                att.getUpdatedAt(), sc.getStudent().getId(), date));

                return true; // 생성
        }

        /** 학생 기준 출석 저장. 학년도로 배정된 반을 서버가 찾는다. */
        @Transactional
        public boolean upsertAttendanceByStudent(Long studentId, Integer schoolYear, LocalDate date,
                        AttendanceStatus status) {
                StudentClass studentClass = studentClassRepository.findByStudentIdAndSchoolYear(studentId, schoolYear)
                                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "STUDENT_CLASS_NOT_FOUND",
                                                "해당 학년도에 배정된 반이 없는 학생입니다."));
                return upsertAttendance(studentClass.getId(), date, status);
        }

        public List<Attendance> findByStudent(Long studentId) {
                return attendanceRepository.findAllByStudentClass_Student_IdOrderByDateAsc(studentId);
        }

        public List<Attendance> findByStudentClass(Long studentClassId) {
                return attendanceRepository.findAllByStudentClassId(studentClassId);
        }

        @Transactional(readOnly = true)
        public List<StudentAttendanceResponse> findStudentAttendances(Long classRoomId, Integer schoolYear,
                        LocalDate date) {
                List<StudentClass> studentClasses = studentClassRepository.findAllByClassRoomIdAndSchoolYear(
                                classRoomId,
                                schoolYear);

                List<Attendance> attendances = attendanceRepository.findAllByStudentClassInAndDate(studentClasses,
                                date);
                Map<Long, Attendance> attendanceByStudentClassId = attendances.stream()
                                .collect(Collectors.toMap(att -> att.getStudentClass().getId(), att -> att));

                return studentClasses.stream()
                                .filter(sc -> sc.isOnRoster(date, attendanceByStudentClassId.get(sc.getId())))
                                .map(sc -> {
                                        String status = Optional.ofNullable(attendanceByStudentClassId.get(sc.getId()))
                                                        .map(a -> a.getStatus().name())
                                                        .orElse("UNCHECKED");

                                        return new StudentAttendanceResponse(
                                                        sc.getStudent().getId(),
                                                        sc.getStudent().getName(),
                                                        status);
                                })
                                .collect(Collectors.toList());
        }

        public List<StudentAttendanceResponse> findYearAttendances(int schoolYear, LocalDate date) {
                // 1) 해당 학년도 전체 학생반 조회
                List<StudentClass> all = studentClassRepository.findAllBySchoolYear(schoolYear);

                // 2) N+1 해결을 위해 출석 정보 한번에 로드
                List<Attendance> attendances = attendanceRepository.findAllByStudentClassInAndDate(all, date);
                Map<Long, Attendance> attendanceByStudentClassId = attendances.stream()
                                .collect(Collectors.toMap(att -> att.getStudentClass().getId(), att -> att));

                // 3) 각 학생반마다 date 기준 출석 조회 & DTO 변환
                return all.stream()
                                .filter(sc -> sc.isOnRoster(date, attendanceByStudentClassId.get(sc.getId())))
                                .map(sc -> {
                                        String status = Optional.ofNullable(attendanceByStudentClassId.get(sc.getId()))
                                                        .map(a -> a.getStatus().name())
                                                        .orElse("UNCHECKED");

                                        return new StudentAttendanceResponse(
                                                        sc.getStudent().getId(),
                                                        sc.getStudent().getName(),
                                                        status);
                                })
                                .collect(Collectors.toList());
        }

        /**
         * classRoomId+date로 학년도별 StudentClass 조회 → 각 학생의 출석 상태 반환
         */
        public List<StudentAttendanceResponse> findStudentAttendancesByClassAndDate(
                        Long classRoomId,
                        LocalDate date) {
                // 1) 학년도는 1월에 시작하므로 날짜의 연도와 같다
                int schoolYear = date.getYear();

                // 2) 해당 학년도, 해당 반에 속한 studentClass 모두 조회
                List<StudentClass> scList = studentClassRepository.findAllByClassRoom_IdAndSchoolYear(classRoomId,
                                schoolYear);

                // 3) N+1 해결을 위해 출석 정보 한번에 로드
                List<Attendance> attendances = attendanceRepository.findAllByStudentClassInAndDate(scList, date);
                Map<Long, Attendance> attendanceByStudentClassId = attendances.stream()
                                .collect(Collectors.toMap(att -> att.getStudentClass().getId(), att -> att));

                // 4) 각 studentClass별로 attendance 조회 후 DTO 변환
                return scList.stream()
                                .filter(sc -> sc.isOnRoster(date, attendanceByStudentClassId.get(sc.getId())))
                                .map(sc -> {
                                        String status = Optional.ofNullable(attendanceByStudentClassId.get(sc.getId()))
                                                        .map(a -> a.getStatus().name())
                                                        .orElse("UNCHECKED");
                                        return new StudentAttendanceResponse(
                                                        sc.getStudent().getId(),
                                                        sc.getStudent().getName(),
                                                        status);
                                })
                                .collect(Collectors.toList());
        }

        public List<SundayAttendanceSummaryResponse> getSundayAttendanceSummary() {
                List<LocalDate> sundays = attendanceRepository.findDistinctSundays();
                AttendanceHistory history = attendanceHistoryLoader.loadUntil(LocalDate.now());
                Map<Integer, List<StudentClass>> studentClassesByYear = loadStudentClassesByYear(sundays);

                return sundays.stream()
                                .map(sunday -> {
                                        List<StudentClass> studentClasses = studentClassesByYear.get(sunday.getYear());
                                        long attendedCount = history.countPresent(sunday);
                                        return new SundayAttendanceSummaryResponse(sunday, attendedCount,
                                                        attendedCount + history.missing(studentClasses, sunday).count(),
                                                        history.countLongTermAbsent(studentClasses, sunday));
                                })
                                .collect(Collectors.toList());
        }

        public List<ClassSundayAttendanceResponse> getSundayAttendanceSummaryForClass(Long classRoomId) {
                // 1. Get all Sundays from attendance data
                List<LocalDate> sundays = attendanceRepository.findDistinctSundays();
                AttendanceHistory history = attendanceHistoryLoader.loadUntil(LocalDate.now());
                Map<Integer, List<StudentClass>> studentClassesByYear = new HashMap<>();
                for (LocalDate sunday : sundays) {
                        studentClassesByYear.computeIfAbsent(sunday.getYear(), year -> studentClassRepository
                                        .findAllByClassRoom_IdAndSchoolYear(classRoomId, year));
                }

                return sundays.stream()
                                .map(sunday -> {
                                        List<StudentClass> studentClasses = studentClassesByYear.get(sunday.getYear());
                                        long attendedCount = attendanceRepository
                                                        .countByClassRoomIdAndDateAndStatusIn(classRoomId, sunday);

                                        return new ClassSundayAttendanceResponse(sunday, attendedCount,
                                                        attendedCount + history.missing(studentClasses, sunday).count(),
                                                        history.countLongTermAbsent(studentClasses, sunday));
                                })
                                .collect(Collectors.toList());
        }

        public List<ClassAttendanceResponse> getAttendanceByClassForDateAndYear(Integer schoolYear, LocalDate date) {
                // 1. 해당 schoolYear의 모든 StudentClass 매핑을 가져옵니다.
                List<StudentClass> studentClasses = studentClassRepository.findAllBySchoolYear(schoolYear);

                // 2. ClassRoom별로 학생들의 출석 정보를 그룹화합니다.
                Map<ClassRoom, List<StudentClass>> studentClassesByRoom = studentClasses.stream()
                                .collect(Collectors.groupingBy(StudentClass::getClassRoom));

                // 3. N+1 해결을 위해 선생님 정보와 출석 정보를 한번에 로드
                List<ClassRoom> classRooms = studentClassesByRoom.keySet().stream().toList();
                List<TeacherClass> teacherClasses = teacherClassRepository.findAllBySchoolYearAndClassRoomIn(schoolYear,
                                classRooms);
                Map<Long, Teacher> teacherByClassRoomId = teacherClasses.stream()
                                .filter(tc -> tc.getTeacher().getDeletedAt() == null)
                                .collect(Collectors.toMap(
                                                tc -> tc.getClassRoom().getId(),
                                                TeacherClass::getTeacher));

                List<Attendance> attendances = attendanceRepository.findAllByStudentClassInAndDate(studentClasses,
                                date);
                Map<Long, Attendance> attendanceByStudentClassId = attendances.stream()
                                .collect(Collectors.toMap(att -> att.getStudentClass().getId(), att -> att));

                // 4. 각 ClassRoom에 대해 ClassAttendanceResponse를 생성합니다.
                return studentClassesByRoom.entrySet().stream()
                                .map(entry -> {
                                        ClassRoom classRoom = entry.getKey();
                                        List<StudentClass> studentsInClass = entry.getValue();

                                        // 5. 해당 ClassRoom의 선생님 이름을 찾습니다.
                                        String teacherName = Optional
                                                        .ofNullable(teacherByClassRoomId.get(classRoom.getId()))
                                                        .map(Teacher::getName)
                                                        .orElse("담당 선생님 없음");

                                        // 6. 학생별 출석 상태를 가져옵니다.
                                        List<StudentAttendanceStatusDto> studentAttendanceStatuses = studentsInClass
                                                        .stream()
                                                        .filter(sc -> sc.isOnRoster(date,
                                                                        attendanceByStudentClassId.get(sc.getId())))
                                                        .map(sc -> {
                                                                AttendanceStatus status = Optional
                                                                                .ofNullable(attendanceByStudentClassId
                                                                                                .get(sc.getId()))
                                                                                .map(Attendance::getStatus)
                                                                                .orElse(AttendanceStatus.UNCHECKED); // 출석
                                                                                                                     // 기록이
                                                                                                                     // 없으면
                                                                                                                     // UNCHECKED

                                                                return new StudentAttendanceStatusDto(
                                                                                sc.getId(),
                                                                                sc.getStudent().getId(),
                                                                                sc.getStudent().getName(),
                                                                                status);
                                                        })
                                                        // 학생 이름순으로 정렬
                                                        .sorted(Comparator.comparing(
                                                                        StudentAttendanceStatusDto::getStudentName))
                                                        .collect(Collectors.toList());

                                        // 7. ClassAttendanceResponse 객체를 생성합니다.
                                        return new ClassAttendanceResponse(
                                                        classRoom.getId(),
                                                        classRoom.getName(),
                                                        teacherName,
                                                        studentAttendanceStatuses);
                                })
                                // 반 이름 또는 학년-반 번호 순으로 정렬
                                .sorted(Comparator
                                                .comparing(ClassAttendanceResponse::getClassName)) // Assuming
                                                                                                   // classRoom.getName()
                                                                                                   // provides a
                                                                                                   // sortable order
                                .collect(Collectors.toList());
        }

        public List<GradeSundayAttendanceResponse> getGradeSundayAttendanceSummary() {
                // 1. 최근 5개 일요일 목록 조회
                LocalDate today = LocalDate.now();

                List<LocalDate> recentSundays = attendanceRepository.findDistinctSundays()
                                .stream()
                                .filter(sunday -> !sunday.isAfter(today))
                                .limit(5) // 최근 5개만
                                .sorted(Comparator.reverseOrder()) // 최신순 정렬
                                .collect(Collectors.toList());

                if (recentSundays.isEmpty()) {
                        return Collections.emptyList();
                }

                // 3. 한 번에 모든 출석 데이터 조회 (1번의 쿼리)
                List<AttendanceRepository.GradeAttendanceProjection> attendanceStats = attendanceRepository
                                .findGradeAttendanceStats(recentSundays);

                // 5. Map으로 변환하여 빠른 조회
                Map<String, Long> attendanceMap = attendanceStats.stream()
                                .collect(Collectors.toMap(
                                                stat -> String.format("%s_%d_%s_%d",
                                                                stat.getSchoolType(), stat.getGrade(), stat.getDate(),
                                                                stat.getSchoolYear()),
                                                AttendanceRepository.GradeAttendanceProjection::getAttendedCount));

                // 4. 학년별 학생 (1~2월도 현재 연도 학년도로 처리)
                AttendanceHistory history = attendanceHistoryLoader.loadUntil(today);
                Map<String, List<StudentClass>> studentClassesByGrade = loadStudentClassesByYear(recentSundays).values()
                                .stream()
                                .flatMap(List::stream)
                                .collect(Collectors.groupingBy(sc -> String.format("%s_%d_%d",
                                                sc.getClassRoom().getSchoolType(), sc.getClassRoom().getGrade(),
                                                sc.getSchoolYear())));

                // 6. 모든 학년 조합 생성 (중1, 중2, 중3, 고1, 고2, 고3)
                List<GradeInfo> allGrades = Arrays.asList(
                                new GradeInfo(ClassRoom.SchoolType.MIDDLE, 1),
                                new GradeInfo(ClassRoom.SchoolType.MIDDLE, 2),
                                new GradeInfo(ClassRoom.SchoolType.MIDDLE, 3),
                                new GradeInfo(ClassRoom.SchoolType.HIGH, 1),
                                new GradeInfo(ClassRoom.SchoolType.HIGH, 2),
                                new GradeInfo(ClassRoom.SchoolType.HIGH, 3));

                // 7. 각 학년별로 일요일 통계 계산
                return allGrades.stream()
                                .map(gradeInfo -> {
                                        List<SundayStatDto> sundayStats = recentSundays.stream()
                                                        .map(sunday -> {
                                                                // 1~2월도 현재 연도 학년도로 처리
                                                                int schoolYear = sunday.getYear();

                                                                String attendanceKey = String.format("%s_%d_%s_%d",
                                                                                gradeInfo.schoolType, gradeInfo.grade,
                                                                                sunday, schoolYear);
                                                                List<StudentClass> studentClasses = studentClassesByGrade
                                                                                .getOrDefault(String.format("%s_%d_%d",
                                                                                                gradeInfo.schoolType,
                                                                                                gradeInfo.grade,
                                                                                                schoolYear),
                                                                                                List.of());

                                                                long attendedCount = attendanceMap
                                                                                .getOrDefault(attendanceKey, 0L);
                                                                long totalCount = attendedCount + history
                                                                                .missing(studentClasses, sunday)
                                                                                .count();

                                                                double attendanceRate = totalCount > 0
                                                                                ? Math.round((double) attendedCount
                                                                                                / totalCount * 1000.0)
                                                                                                / 10.0
                                                                                : 0.0;

                                                                return new SundayStatDto(sunday, attendedCount,
                                                                                totalCount, attendanceRate,
                                                                                history.countLongTermAbsent(
                                                                                                studentClasses,
                                                                                                sunday));
                                                        })
                                                        .collect(Collectors.toList());

                                        String gradeName = (gradeInfo.schoolType == ClassRoom.SchoolType.MIDDLE ? "중 "
                                                        : "고 ")
                                                        + gradeInfo.grade;

                                        return new GradeSundayAttendanceResponse(
                                                        gradeInfo.schoolType,
                                                        gradeInfo.grade,
                                                        gradeName,
                                                        sundayStats);
                                })
                                .collect(Collectors.toList());
        }

        private Map<Integer, List<StudentClass>> loadStudentClassesByYear(Collection<LocalDate> dates) {
                return dates.stream()
                                .map(LocalDate::getYear)
                                .distinct()
                                .collect(Collectors.toMap(year -> year, studentClassRepository::findAllBySchoolYear));
        }

        /** 대시보드용 하루 통계. 학년도는 날짜의 연도로 정한다. */
        public DailyAttendanceStatsResponse getDailyAttendanceStats(LocalDate date) {
                int schoolYear = date.getYear();
                List<StudentClass> studentClasses = studentClassRepository.findAllBySchoolYear(schoolYear);
                AttendanceHistory history = attendanceHistoryLoader.loadUntil(date);
                List<AttendanceStatus> missing = history.missing(studentClasses, date)
                                .map(sc -> Optional.ofNullable(history.statusOn(sc.getStudent().getId(), date))
                                                .orElse(AttendanceStatus.UNCHECKED))
                                .toList();
                DailyAttendanceStatsResponse.Counts students = DailyAttendanceStatsResponse.Counts.of(
                                history.countStatus(date, AttendanceStatus.ATTEND),
                                history.countStatus(date, AttendanceStatus.LATE),
                                Collections.frequency(missing, AttendanceStatus.ABSENT),
                                Collections.frequency(missing, AttendanceStatus.OTHER),
                                Collections.frequency(missing, AttendanceStatus.UNCHECKED),
                                history.countLongTermAbsent(studentClasses, date));

                Map<Long, AttendanceTeacher.AttendanceStatus> teacherStatusById = attendanceTeacherRepository
                                .findStatusesByDate(date).stream()
                                .collect(Collectors.toMap(AttendanceTeacherRepository.TeacherStatus::getTeacherId,
                                                AttendanceTeacherRepository.TeacherStatus::getStatus));
                List<Optional<AttendanceTeacher.AttendanceStatus>> teacherStatuses = teacherRepository
                                .findRosterOn(date).stream()
                                .map(teacher -> Optional.ofNullable(teacherStatusById.get(teacher.getId())))
                                .toList();
                DailyAttendanceStatsResponse.Counts teachers = DailyAttendanceStatsResponse.Counts.of(
                                Collections.frequency(teacherStatuses, Optional.of(AttendanceTeacher.AttendanceStatus.ATTEND)),
                                Collections.frequency(teacherStatuses, Optional.of(AttendanceTeacher.AttendanceStatus.LATE)),
                                Collections.frequency(teacherStatuses, Optional.of(AttendanceTeacher.AttendanceStatus.ABSENT)),
                                Collections.frequency(teacherStatuses, Optional.of(AttendanceTeacher.AttendanceStatus.OTHER)),
                                Collections.frequency(teacherStatuses, Optional.empty()),
                                0);
                return new DailyAttendanceStatsResponse(date, schoolYear, students, teachers);
        }

        // Helper class for grade information
        private static class GradeInfo {
                ClassRoom.SchoolType schoolType;
                Integer grade;

                GradeInfo(ClassRoom.SchoolType schoolType, Integer grade) {
                        this.schoolType = schoolType;
                        this.grade = grade;
                }
        }

        @lombok.Data
        @lombok.AllArgsConstructor
        public static class AttendanceUpdateMessage {
                private String type; // STUDENT, TEACHER, PARENT
                private Long id; // studentClassId or teacherId or studentId
                private String name;
                private String status;
                @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSS")
                private java.time.LocalDateTime timestamp;
                private Long studentId; // 학생/학부모 메시지에만 존재, 교사는 null
                @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
                private LocalDate date; // 출석 대상 날짜 (저장 시각이 아님)
        }
}
