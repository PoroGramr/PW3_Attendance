package com.jspark.pw3_attendant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom.SchoolType;
import com.jspark.pw3_attendant.domain.Student.Student;
import com.jspark.pw3_attendant.domain.StudentClass.StudentClass;
import com.jspark.pw3_attendant.repository.ClassRoom.ClassRoomRepository;
import com.jspark.pw3_attendant.repository.StudentClass.StudentClassRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
class YearPromotionIntegrationTest {

    private static final int FROM = LocalDate.now().getYear();

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager em;
    @Autowired private ClassRoomRepository classRoomRepository;
    @Autowired private StudentClassRepository studentClassRepository;

    private Student middle1;
    private Student middle3;
    private Student high3;
    private Student deleted;
    private Student graduated;

    @BeforeEach
    void setUp() {
        ClassRoom m1 = classRoom(SchoolType.MIDDLE, 1, 5);
        classRoom(SchoolType.MIDDLE, 2, 5); // 이미 있는 반은 재사용
        ClassRoom m3 = classRoom(SchoolType.MIDDLE, 3, 5);
        ClassRoom h3 = classRoom(SchoolType.HIGH, 3, 5);
        middle1 = assign(m1);
        middle3 = assign(m3);
        high3 = assign(h3);
        deleted = assign(m1);
        deleted.setDeletedAt(LocalDateTime.now());
        graduated = assign(m1);
        graduated.setIsGraduated(true);
        em.flush();
        em.clear();
    }

    @Test
    @DisplayName("기본은 미리보기이며 아무것도 저장하지 않는다")
    void dryRunByDefault() throws Exception {
        long rooms = classRoomRepository.count();
        promote("{\"fromYear\":" + FROM + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.promotedCount").value(2))
                .andExpect(jsonPath("$.graduatedCount").value(1))
                .andExpect(jsonPath("$.createdClassRooms.length()").value(1))
                .andExpect(jsonPath("$.createdClassRooms[0]").value("고 1-5"));
        em.flush();
        em.clear();
        assertThat(classRoomRepository.count()).isEqualTo(rooms);
        assertThat(studentClassRepository.countBySchoolYear(FROM + 1)).isZero();
        assertThat(em.find(Student.class, high3.getId()).getIsGraduated()).isFalse();
    }

    @Test
    @DisplayName("반 생성, 진급, 졸업을 한 번에 처리하고 다시 실행해도 중복되지 않는다")
    void promotesOnce() throws Exception {
        String body = "{\"fromYear\":" + FROM + ",\"dryRun\":false}";
        promote(body).andExpect(status().isOk()).andExpect(jsonPath("$.promotedCount").value(2));
        em.flush();
        em.clear();
        assertThat(nextClassName(middle1)).isEqualTo("중 2-5");
        assertThat(nextClassName(middle3)).isEqualTo("고 1-5");
        assertThat(nextClassName(high3)).isNull();
        assertThat(nextClassName(deleted)).isNull();
        assertThat(nextClassName(graduated)).isNull();
        assertThat(em.find(Student.class, high3.getId()).getIsGraduated()).isTrue();
        assertThat(studentClassRepository.countBySchoolYear(FROM)).isEqualTo(5);

        promote(body).andExpect(status().isOk())
                .andExpect(jsonPath("$.promotedCount").value(0))
                .andExpect(jsonPath("$.graduatedCount").value(0))
                .andExpect(jsonPath("$.alreadyAssignedCount").value(2))
                .andExpect(jsonPath("$.createdClassRooms.length()").value(0));
        em.flush();
        assertThat(studentClassRepository.countBySchoolYear(FROM + 1)).isEqualTo(2);
    }

    @Test
    @DisplayName("작년과 올해가 아닌 학년도는 거부한다")
    void rejectsWrongYear() throws Exception {
        for (String year : new String[] {"null", "" + (FROM - 2), "" + (FROM + 1)}) {
            promote("{\"fromYear\":" + year + ",\"dryRun\":false}").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_PROMOTION_YEAR"));
        }
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("관리자가 아니면 실행할 수 없다")
    void adminOnly() throws Exception {
        promote("{\"fromYear\":" + FROM + "}").andExpect(status().isForbidden());
    }

    private ResultActions promote(String body) throws Exception {
        return mockMvc.perform(post("/api/student-classes/promote-year")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String nextClassName(Student student) {
        return studentClassRepository.findByStudentIdAndSchoolYear(student.getId(), FROM + 1)
                .map(sc -> sc.getClassRoom().getName()).orElse(null);
    }

    private ClassRoom classRoom(SchoolType type, int grade, int number) {
        ClassRoom classRoom = new ClassRoom();
        classRoom.setSchoolType(type);
        classRoom.setGrade(grade);
        classRoom.setClassNumber(number);
        em.persist(classRoom);
        return classRoom;
    }

    private Student assign(ClassRoom classRoom) {
        Student student = new Student();
        student.setName("학생");
        student.setBirth(LocalDate.of(2012, 1, 2));
        em.persist(student);
        StudentClass studentClass = new StudentClass();
        studentClass.setStudent(student);
        studentClass.setClassRoom(classRoom);
        studentClass.setSchoolYear(FROM);
        em.persist(studentClass);
        return student;
    }
}
