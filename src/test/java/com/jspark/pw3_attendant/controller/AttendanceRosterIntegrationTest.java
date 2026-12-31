package com.jspark.pw3_attendant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jspark.pw3_attendant.domain.Attendance.Attendance;
import com.jspark.pw3_attendant.domain.Attendance.Attendance.AttendanceStatus;
import com.jspark.pw3_attendant.domain.Attendance.AttendanceTeacher;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import com.jspark.pw3_attendant.domain.Teacher.Teacher;
import com.jspark.pw3_attendant.service.Attendance.AttendanceAnalysisService;
import com.jspark.pw3_attendant.service.Attendance.AttendanceService;
import com.jspark.pw3_attendant.service.Attendance.AttendanceService.AttendanceUpdateMessage;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
class AttendanceRosterIntegrationTest {

    private static final LocalDate BEFORE = LocalDate.of(2026, 3, 8); // 일요일
    private static final LocalDate AFTER = LocalDate.of(2026, 4, 5);  // 일요일, 신규 학생 등록일

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager em;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AttendanceAnalysisService analysisService;
    @Autowired private AttendanceService attendanceService;
    @MockBean private SimpMessagingTemplate messagingTemplate;

    private ClassRoom room;
    private ClassRoom otherRoom;
    private StudentClass oldStudent;
    private StudentClass newStudent;

    @BeforeEach
    void setUp() {
        room = classRoom(1);
        otherRoom = classRoom(2);
        oldStudent = assign("기존학생", LocalDate.of(2026, 1, 1), room);
        newStudent = assign("신규학생", AFTER, room);
        em.flush();
        em.clear();
    }

    @Test
    @DisplayName("명단 API는 등록일 이후 날짜에만 학생을 포함하고 date가 없으면 전체를 반환한다")
    void rosterByDate() throws Exception {
        String grouped = "/api/student-classes/school-year/2026";
        expectSize(grouped + "?date=" + BEFORE, "$[0].students.length()", 1);
        expectSize(grouped + "?date=" + AFTER, "$[0].students.length()", 2);
        expectSize(grouped, "$[0].students.length()", 2);

        String single = "/api/student-classes/classroom/" + room.getId() + "?schoolYear=2026";
        expectSize(single + "&date=" + BEFORE, "$.length()", 1);
        expectSize(single, "$.length()", 2);

        String detail = "/api/student-classes/class/" + room.getId() + "/year/2026";
        expectSize(detail + "?date=" + BEFORE, "$.length()", 1);
        expectSize(detail, "$.length()", 2);
    }

    @Test
    @DisplayName("명단이 비는 날짜에도 반은 응답에 남는다")
    void emptyRosterKeepsClassRoom() throws Exception {
        expectSize("/api/student-classes/school-year/2026?date=2025-12-28", "$.length()", 1);
        expectSize("/api/student-classes/school-year/2026?date=2025-12-28", "$[0].students.length()", 0);
    }

    @Test
    @DisplayName("날짜별 출석 조회는 모두 같은 명단을 사용한다")
    void attendanceQueriesUseRoster() throws Exception {
        expectSize("/api/attendances/year/2026/date/" + BEFORE, "$.length()", 1);
        expectSize("/api/attendances/class/" + room.getId() + "/year/2026/date/" + BEFORE, "$.length()", 1);
        expectSize("/api/attendances/classrooms/" + room.getId() + "/date/" + BEFORE, "$.length()", 1);
        expectSize("/api/attendances/classrooms/" + room.getId() + "/date/" + AFTER, "$.length()", 2);
        mockMvc.perform(get("/api/attendances/classes/year/2026/date/" + BEFORE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].students.length()").value(1))
                .andExpect(jsonPath("$[0].students[0].studentClassId").value(oldStudent.getId()))
                .andExpect(jsonPath("$[0].students[0].studentId").value(oldStudent.getStudent().getId()));
        String summary = mockMvc.perform(get("/api/attendances/summary-by-date")
                        .param("date", BEFORE.toString()).param("schoolYear", "2026"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(summary).contains("\"studentId\":" + oldStudent.getStudent().getId() + ",")
                .doesNotContain("\"studentId\":" + newStudent.getStudent().getId() + ",");
    }

    @Test
    @DisplayName("등록 전이라도 그날 출석했으면 포함하고, 미체크 기록만 있으면 제외한다")
    void attendanceBeforeRegistration() throws Exception {
        Attendance attendance = attend(newStudent, BEFORE, AttendanceStatus.ATTEND);
        expectSize("/api/student-classes/school-year/2026?date=" + BEFORE, "$[0].students.length()", 2);
        expectSize("/api/attendances/year/2026/date/" + BEFORE, "$.length()", 2);

        em.find(Attendance.class, attendance.getId()).setStatus(AttendanceStatus.UNCHECKED);
        em.flush();
        expectSize("/api/student-classes/school-year/2026?date=" + BEFORE, "$[0].students.length()", 1);
    }

    @Test
    @DisplayName("통계의 전체 인원도 날짜별 명단 기준이다")
    void totalsUseRoster() {

        attend(oldStudent, BEFORE, AttendanceStatus.ATTEND);
        var report = analysisService.getMonthlyClassAttendanceReport(2026, 3, 2026, 50).getClasses().get(0);
        assertThat(report.getTotalStudents()).isEqualTo(1);
        assertThat(report.getWeeklyStats().get(1).getAttendanceRate()).isEqualTo(100.0);
        assertThat(report.getAttendanceRate()).isEqualTo(20.0); // 3월 일요일 5번 중 1번 출석

        var april = analysisService.getMonthlyClassAttendanceReport(2026, 4, 2026, 50).getClasses().get(0);
        assertThat(april.getTotalStudents()).isEqualTo(2);
        assertThat(april.getPreviousMonthAttendanceRate()).isEqualTo(20.0);
    }

    @Test
    @DisplayName("일요일 요약 통계의 날짜별 전체 인원에서 등록 전 학생이 빠진다")
    void sundaySummariesUseRoster() throws Exception {
        attend(oldStudent, BEFORE, AttendanceStatus.ATTEND);
        attend(oldStudent, AFTER, AttendanceStatus.ATTEND);
        // 최신순: [0]=AFTER, [1]=BEFORE
        mockMvc.perform(get("/api/attendances/classrooms/" + room.getId() + "/sundays/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].totalCount").value(2))
                .andExpect(jsonPath("$[1].totalCount").value(1));
        var sundays = attendanceService.getSundayAttendanceSummary();
        assertThat(sundays.get(0).getTotalCount() - sundays.get(1).getTotalCount()).isEqualTo(1);
        JsonNode grade = objectMapper.valueToTree(attendanceService.getGradeSundayAttendanceSummary()).get(0);
        assertThat(grade.findValuesAsText("totalCount")).containsExactlyInAnyOrder("1", "2");
        assertThat(grade.findValuesAsText("attendanceRate")).containsExactlyInAnyOrder("100.0", "50.0");
    }

    @Test
    @DisplayName("1~2월 날짜도 그해 학년도의 반으로 조회한다")
    void schoolYearStartsInJanuary() throws Exception {
        LocalDate january = LocalDate.of(2026, 1, 4);
        attend(oldStudent, january, AttendanceStatus.ATTEND);
        expectSize("/api/attendances/classrooms/" + room.getId() + "/date/" + january, "$.length()", 1);
        expectSize("/api/attendances/classrooms/" + room.getId() + "/sundays/summary", "$[0].totalCount", 1);
    }

    @Test
    @DisplayName("registered_at이 없는 학생은 생성일을 등록일로 본다")
    void fallsBackToCreatedAt() throws Exception {
        assign("등록일없음", null, room);
        em.flush();
        em.clear();
        String roster = "/api/student-classes/school-year/2026?date=";
        expectSize(roster + AFTER, "$[0].students.length()", 2);
        expectSize(roster + LocalDate.now(), "$[0].students.length()", 3);
    }

    @Test
    @DisplayName("장기 미출석은 명단에 표시하고 모든 통계의 전체 인원에서 뺀다")
    void longTermAbsentExcludedFromStats() throws Exception {
        LocalDate first = LocalDate.of(2026, 3, 1);
        for (int i = 0; i < 4; i++) {
            attend(oldStudent, first.plusWeeks(i), i == 3 ? AttendanceStatus.LATE : AttendanceStatus.ATTEND);
        }
        StudentClass absent = assign("장기미출석", first, room);
        LocalDate target = first.plusWeeks(4);
        attend(oldStudent, target, AttendanceStatus.LATE);

        mockMvc.perform(get("/api/student-classes/school-year/2026?date=" + target)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].students.length()").value(2))
                .andExpect(jsonPath("$[0].students[?(@.id==" + absent.getId() + ")].longTermAbsent").value(true))
                .andExpect(jsonPath("$[0].students[?(@.id==" + oldStudent.getId() + ")].longTermAbsent").value(false))
                .andExpect(jsonPath("$[0].students[?(@.id==" + oldStudent.getId() + ")].lastAttendedDate")
                        .value(target.toString()))
                .andExpect(jsonPath("$[0].students[?(@.id==" + oldStudent.getId() + ")].attendanceStreak").value(5))
                .andExpect(jsonPath("$[0].students[?(@.id==" + oldStudent.getId() + ")].lateStreak").value(2));

        mockMvc.perform(get("/api/attendances/summary/daily?date=" + target)).andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(target.toString()))
                .andExpect(jsonPath("$.schoolYear").value(2026))
                .andExpect(jsonPath("$.students.lateCount").value(1))
                .andExpect(jsonPath("$.students.totalCount").value(1))
                .andExpect(jsonPath("$.students.longTermAbsentCount").value(1))
                .andExpect(jsonPath("$.students.attendanceRate").value(100.0));
        // 한 주 전에는 아직 장기 미출석이 아니다
        mockMvc.perform(get("/api/attendances/summary/daily?date=" + target.minusWeeks(1)))
                .andExpect(jsonPath("$.students.uncheckedCount").value(1))
                .andExpect(jsonPath("$.students.totalCount").value(2))
                .andExpect(jsonPath("$.students.longTermAbsentCount").value(0))
                .andExpect(jsonPath("$.students.attendanceRate").value(50.0));

        assertThat(attendanceService.getSundayAttendanceSummary().get(0))
                .hasFieldOrPropertyWithValue("totalCount", 1L).hasFieldOrPropertyWithValue("longTermAbsentCount", 1L);
        assertThat(attendanceService.getSundayAttendanceSummaryForClass(room.getId()).get(0))
                .hasFieldOrPropertyWithValue("totalCount", 1L).hasFieldOrPropertyWithValue("longTermAbsentCount", 1L);
        assertThat(attendanceService.getGradeSundayAttendanceSummary().get(0).getSundayStats())
                .filteredOn(stat -> stat.getSunday().equals(target)).singleElement()
                .hasFieldOrPropertyWithValue("totalCount", 1L).hasFieldOrPropertyWithValue("longTermAbsentCount", 1L);
        var monthly = analysisService.getMonthlyClassAttendanceReport(2026, 3, 2026, 50).getClasses().get(0);
        assertThat(monthly.getTotalStudents()).isEqualTo(1);
        assertThat(monthly.getLongTermAbsentCount()).isEqualTo(1);
        assertThat(monthly.getWeeklyStats().get(4).getAttendanceRate()).isEqualTo(100.0);
    }

    @Test
    @DisplayName("studentId로 출석을 저장, 수정, 조회하고 메시지에 날짜와 studentId를 담는다")
    void markByStudentId() throws Exception {
        Long studentId = oldStudent.getStudent().getId();
        String url = "/api/attendances/students/" + studentId;
        mark(url + "/" + BEFORE + "?schoolYear=2026", "ATTEND").andExpect(status().isCreated());
        mark(url + "/" + BEFORE + "?schoolYear=2026", "LATE").andExpect(status().isOk());

        mockMvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].studentId").value(studentId))
                .andExpect(jsonPath("$[0].studentClassId").value(oldStudent.getId()))
                .andExpect(jsonPath("$[0].date").value(BEFORE.toString()))
                .andExpect(jsonPath("$[0].status").value("LATE"));

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate, org.mockito.Mockito.times(2))
                .convertAndSend(eq("/topic/attendance"), captor.capture());
        AttendanceUpdateMessage message = (AttendanceUpdateMessage) captor.getValue();
        assertThat(message.getId()).isEqualTo(oldStudent.getId());
        JsonNode json = objectMapper.valueToTree(message);
        assertThat(json.get("studentId").asLong()).isEqualTo(studentId);
        assertThat(json.get("date").asText()).isEqualTo(BEFORE.toString());

        mark(url + "/" + BEFORE + "?schoolYear=2030", "ATTEND").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("STUDENT_CLASS_NOT_FOUND"));
    }

    @Test
    @DisplayName("같은 학년도 중복 배정은 409이고, 반 변경은 studentClassId와 출석을 유지한다")
    void duplicateAssignmentAndChange() throws Exception {
        attend(oldStudent, BEFORE, AttendanceStatus.ATTEND);
        Long studentId = oldStudent.getStudent().getId();
        String body = """
                {"studentId":%d,"classRoomId":%d,"schoolYear":2026}""".formatted(studentId, otherRoom.getId());
        mockMvc.perform(post("/api/student-classes").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STUDENT_ALREADY_ASSIGNED"));
        mockMvc.perform(put("/api/student-classes").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(oldStudent.getId()))
                .andExpect(jsonPath("$.classRoomId").value(otherRoom.getId()));
        expectSize("/api/attendances/students/" + studentId, "$.length()", 1);
    }

    @Test
    @DisplayName("학생 등록일은 생략하면 오늘, 수정에서 생략하면 기존 값을 유지한다")
    void registeredAtOnSaveAndUpdate() throws Exception {
        String base = "{\"name\":\"학생\",\"birth\":\"2012-01-02\"";
        String created = mockMvc.perform(post("/api/students").contentType(MediaType.APPLICATION_JSON).content(base + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registeredAt").value(LocalDate.now().toString()))
                .andReturn().getResponse().getContentAsString();
        String url = "/api/students/" + objectMapper.readTree(created).get("id").asLong();
        mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON)
                        .content(base + ",\"registeredAt\":\"2026-03-01\"}"))
                .andExpect(jsonPath("$.registeredAt").value("2026-03-01"));
        mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(base + "}"))
                .andExpect(jsonPath("$.registeredAt").value("2026-03-01"));
    }

    @Test
    @DisplayName("교사 명단과 통계는 등록일과 삭제일을 기준으로 한다")
    void teacherRosterFollowsRegistrationAndDeletion() throws Exception {
        Teacher current = teacher("가현재", BEFORE, null);
        Teacher later = teacher("나나중등록", AFTER, null);
        Teacher retired = teacher("다퇴임", BEFORE.minusYears(1), AFTER.atTime(12, 0));
        Teacher left = teacher("라이미퇴임", BEFORE.minusYears(1), BEFORE.atStartOfDay());
        teacherAttendance(retired, BEFORE, AttendanceTeacher.AttendanceStatus.LATE);
        em.flush();
        em.clear();

        // 등록일 당일부터, 삭제일 전날까지 보인다
        expectTeachers(BEFORE.minusDays(1), retired, left);
        expectTeachers(BEFORE, current, retired);
        expectTeachers(AFTER.minusDays(1), current, retired);
        expectTeachers(AFTER, current, later);

        mockMvc.perform(get("/api/attendances/summary/daily?date=" + BEFORE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.teachers.lateCount").value(1))
                .andExpect(jsonPath("$.teachers.uncheckedCount").value(1))
                .andExpect(jsonPath("$.teachers.totalCount").value(2))
                .andExpect(jsonPath("$.teachers.attendanceRate").value(50.0));
        // 날짜 없이 부르면 지금처럼 현재 교사 전체
        expectSize("/api/teacher", "$.length()", 2);
    }

    @Test
    @DisplayName("등록 전이거나 삭제된 교사도 그날 출석했으면 명단에 포함하고, 결석 기록만으로는 포함하지 않는다")
    void attendedTeacherIsAlwaysOnRoster() throws Exception {
        Teacher early = teacher("가등록전", AFTER, null);
        Teacher sameDay = teacher("나당일삭제", BEFORE.minusYears(1), BEFORE.atTime(15, 0));
        Teacher absent = teacher("다결석", AFTER, null);
        teacherAttendance(early, BEFORE, AttendanceTeacher.AttendanceStatus.ATTEND);
        teacherAttendance(sameDay, BEFORE, AttendanceTeacher.AttendanceStatus.LATE);
        teacherAttendance(absent, BEFORE, AttendanceTeacher.AttendanceStatus.ABSENT);
        em.flush();
        em.clear();
        expectTeachers(BEFORE, early, sameDay);
    }

    @Test
    @DisplayName("교사 등록일은 생략하면 오늘이고, 수정할 때 생략하면 유지된다")
    void teacherRegisteredAt() throws Exception {
        String today = LocalDate.now().toString();
        mockMvc.perform(post("/api/teacher").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"새교사\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registeredAt").value(today));
        Teacher saved = teacher("기존교사", BEFORE, null);
        em.flush();
        String url = "/api/teacher/" + saved.getId();
        mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"이름변경\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registeredAt").value(BEFORE.toString()));
        mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"이름변경\",\"registeredAt\":\"" + AFTER + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registeredAt").value(AFTER.toString()));
    }

    @Test
    @DisplayName("휴직 기간에는 명단과 통계에서 빠지고, 복귀일부터 다시 나온다")
    void teacherOnLeave() throws Exception {
        LocalDate registered = BEFORE.minusYears(1);
        Teacher stay = teacher("가계속", registered, null);
        Teacher soldier = teacher("나입대", registered, null);
        em.flush();
        String url = "/api/teacher/" + soldier.getId() + "/leaves";
        LocalDate back = BEFORE.plusWeeks(4);
        leave(post(url), BEFORE, back, "MILITARY").andExpect(status().isCreated())
                .andExpect(jsonPath("$.startDate").value(BEFORE.toString()))
                .andExpect(jsonPath("$.returnDate").value(back.toString()));
        // 휴가 나와서 출석한 날은 포함하고 휴직은 유지한다
        teacherAttendance(soldier, BEFORE.plusWeeks(1), AttendanceTeacher.AttendanceStatus.ATTEND);
        em.flush();
        em.clear();

        expectTeachers(BEFORE.minusDays(1), stay, soldier);
        expectTeachers(BEFORE, stay);
        expectTeachers(BEFORE.plusWeeks(1), stay, soldier);
        expectTeachers(BEFORE.plusWeeks(2), stay);
        expectTeachers(back.minusDays(1), stay);
        expectTeachers(back, stay, soldier);
        mockMvc.perform(get("/api/attendances/summary/daily?date=" + BEFORE))
                .andExpect(jsonPath("$.teachers.totalCount").value(1));
        mockMvc.perform(get("/api/teacher?date=" + BEFORE.plusWeeks(1)))
                .andExpect(jsonPath("$[0].currentLeave").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[1].currentLeave.reason").value("MILITARY"));
    }

    @Test
    @DisplayName("휴직 중이어도 교사 관리 목록에는 남고, 복귀일을 넣거나 기록을 지우면 돌아온다")
    void returnFromLeave() throws Exception {
        LocalDate today = LocalDate.now();
        Teacher teacher = teacher("유학", today.minusYears(1), null);
        em.flush();
        String url = "/api/teacher/" + teacher.getId() + "/leaves";
        String body = leave(post(url), today.minusMonths(1), null, "STUDY_ABROAD").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String leaveUrl = url + "/" + com.jayway.jsonpath.JsonPath.read(body, "$.id");
        mockMvc.perform(get("/api/teacher")).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].currentLeave.reason").value("STUDY_ABROAD"));
        mockMvc.perform(get("/api/teacher/" + teacher.getId()))
                .andExpect(jsonPath("$.currentLeave.reason").value("STUDY_ABROAD"));
        expectTeachers(today);

        leave(put(leaveUrl), today.minusMonths(1), today, "STUDY_ABROAD").andExpect(status().isOk());
        em.flush();
        expectTeachers(today, teacher);
        mockMvc.perform(get("/api/teacher"))
                .andExpect(jsonPath("$[0].currentLeave").value(org.hamcrest.Matchers.nullValue()));
        expectSize(url, "$.length()", 1);

        mockMvc.perform(delete(leaveUrl)).andExpect(status().isNoContent());
        em.flush();
        expectSize(url, "$.length()", 0);
        expectTeachers(today.minusDays(7), teacher);
    }

    @Test
    @DisplayName("잘못된 휴직 기간, 겹치는 기간, 다른 교사의 기록은 거절한다")
    void rejectsInvalidLeave() throws Exception {
        Teacher teacher = teacher("교사", BEFORE.minusYears(1), null);
        Teacher other = teacher("다른교사", BEFORE.minusYears(1), null);
        em.flush();
        String url = "/api/teacher/" + teacher.getId() + "/leaves";
        leave(post(url), BEFORE, BEFORE, "OTHER").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LEAVE_PERIOD"));
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        String body = leave(post(url), BEFORE, AFTER, "OTHER").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Object id = com.jayway.jsonpath.JsonPath.read(body, "$.id");
        leave(post(url), AFTER.minusDays(1), null, "OTHER").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEACHER_LEAVE_OVERLAPPED"));
        leave(post(url), BEFORE.minusDays(7), null, "OTHER").andExpect(status().isConflict());
        // 복귀한 날부터 다시 휴직할 수 있고, 자기 기간은 수정할 수 있다
        leave(post(url), AFTER, null, "OTHER").andExpect(status().isCreated());
        leave(put(url + "/" + id), BEFORE.plusDays(1), AFTER, "OTHER").andExpect(status().isOk());
        leave(put("/api/teacher/" + other.getId() + "/leaves/" + id), BEFORE, AFTER, "OTHER")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TEACHER_LEAVE_NOT_FOUND"));
        mockMvc.perform(get("/api/teacher/999999/leaves")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEACHER_NOT_FOUND"));
    }

    private org.springframework.test.web.servlet.ResultActions leave(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            LocalDate start, LocalDate back, String reason) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(
                "{\"startDate\":\"" + start + "\",\"returnDate\":" + (back == null ? "null" : "\"" + back + "\"")
                        + ",\"reason\":\"" + reason + "\"}"));
    }

    @Test
    @DisplayName("일별 리포트의 반 이름 옆에 그 날짜의 담당 교사 이름을 붙인다")
    void reportShowsClassTeachers() throws Exception {
        LocalDate registered = BEFORE.minusYears(1);
        assignTeacher(teacher("나교사", registered, null), 2026);
        assignTeacher(teacher("가퇴임", registered, AFTER.atStartOfDay()), 2026); // 이후 삭제된 교사는 당시 담당으로 나온다
        assignTeacher(teacher("다나중등록", AFTER, null), 2026);
        assignTeacher(teacher("라작년담당", registered, null), 2025);
        attend(oldStudent, BEFORE, AttendanceStatus.ATTEND);
        attend(oldStudent, AFTER, AttendanceStatus.ATTEND);
        em.flush();
        em.clear();
        String student = oldStudent.getStudent().getName();
        expectReport(BEFORE, "중 1-" + room.getClassNumber() + " (가퇴임, 나교사): " + student);
        expectReport(AFTER, "중 1-" + room.getClassNumber() + " (나교사, 다나중등록): " + student);
    }

    @Test
    @DisplayName("담당 교사가 없는 반은 리포트에 괄호를 붙이지 않는다")
    void reportWithoutTeacher() throws Exception {
        attend(oldStudent, BEFORE, AttendanceStatus.ATTEND);
        em.flush();
        em.clear();
        expectReport(BEFORE, "중 1-" + room.getClassNumber() + ": " + oldStudent.getStudent().getName());
    }

    @Test
    @DisplayName("이후 삭제된 학생이 출석했던 날짜의 리포트에도 그 학생 이름이 나온다")
    void reportIncludesLaterDeletedStudent() throws Exception {
        StudentClass deleted = assign("가삭제", BEFORE.minusYears(1), room);
        attend(oldStudent, BEFORE, AttendanceStatus.ATTEND);
        attend(deleted, BEFORE, AttendanceStatus.LATE);
        ReflectionTestUtils.setField(deleted.getStudent(), "deletedAt", LocalDateTime.now());
        em.flush();
        em.clear();
        expectReport(BEFORE, "학생: 2명");
        expectReport(BEFORE, "중 1-" + room.getClassNumber() + ": "
                + java.util.stream.Stream.of("가삭제", oldStudent.getStudent().getName()).sorted()
                        .collect(java.util.stream.Collectors.joining(", ")));
    }

    private void expectReport(LocalDate date, String line) throws Exception {
        String report = mockMvc.perform(get("/api/attendances/report-by-date?date=" + date)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(report.lines()).contains(line);
    }

    private void assignTeacher(Teacher teacher, int schoolYear) {
        var teacherClass = new com.jspark.pw3_attendant.domain.TeacherClass.TeacherClass();
        teacherClass.setTeacher(teacher);
        teacherClass.setClassRoom(room);
        teacherClass.setSchoolYear(schoolYear);
        em.persist(teacherClass);
    }

    private void expectTeachers(LocalDate date, Teacher... teachers) throws Exception {
        Integer[] ids = java.util.Arrays.stream(teachers).map(t -> t.getId().intValue()).toArray(Integer[]::new);
        for (String[] api : new String[][] {
                {"/api/teacher?date=", "$[*].id"},
                {"/api/attendance/teachers/status?date=", "$[*].teacherId"},
                {"/api/attendances/summary-by-date?schoolYear=2026&date=", "$.teacherAttendances[*].teacherId"}}) {
            mockMvc.perform(get(api[0] + date)).andExpect(status().isOk())
                    .andExpect(jsonPath(api[1]).value(org.hamcrest.Matchers.equalTo(java.util.List.of(ids))));
        }
    }

    private Teacher teacher(String name, LocalDate registeredAt, LocalDateTime deletedAt) {
        Teacher teacher = new Teacher();
        teacher.setName(name);
        teacher.setRegisteredAt(registeredAt);
        ReflectionTestUtils.setField(teacher, "deletedAt", deletedAt);
        em.persist(teacher);
        return teacher;
    }

    private void teacherAttendance(Teacher teacher, LocalDate date, AttendanceTeacher.AttendanceStatus value) {
        AttendanceTeacher attendance = new AttendanceTeacher();
        attendance.setTeacher(teacher);
        attendance.setDate(date);
        attendance.setStatus(value);
        em.persist(attendance);
    }

    private void expectSize(String url, String path, int size) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath(path).value(size));
    }

    private org.springframework.test.web.servlet.ResultActions mark(String url, String value) throws Exception {
        return mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + value + "\"}"));
    }

    private ClassRoom classRoom(int number) {
        ClassRoom classRoom = new ClassRoom();
        ReflectionTestUtils.setField(classRoom, "schoolType", ClassRoom.SchoolType.MIDDLE);
        ReflectionTestUtils.setField(classRoom, "grade", 1);
        ReflectionTestUtils.setField(classRoom, "classNumber", number);
        em.persist(classRoom);
        return classRoom;
    }

    private StudentClass assign(String name, LocalDate registeredAt, ClassRoom classRoom) {
        Student student = new Student();
        student.setName(name);
        student.setBirth(LocalDate.of(2012, 1, 2));
        student.setRegisteredAt(registeredAt);
        em.persist(student);
        StudentClass studentClass = new StudentClass();
        studentClass.setStudent(student);
        studentClass.setClassRoom(classRoom);
        studentClass.setSchoolYear(2026);
        em.persist(studentClass);
        return studentClass;
    }

    private Attendance attend(StudentClass studentClass, LocalDate date, AttendanceStatus value) {
        Attendance attendance = new Attendance();
        attendance.setStudentClass(em.getReference(StudentClass.class, studentClass.getId()));
        attendance.setDate(date);
        attendance.setStatus(value);
        em.persist(attendance);
        em.flush();
        em.clear();
        return attendance;
    }
}
