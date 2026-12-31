package com.jspark.pw3_attendant.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jspark.pw3_attendant.domain.admin.AdminAccount;
import com.jspark.pw3_attendant.domain.admin.AdminAccountRecovery;
import com.jspark.pw3_attendant.domain.admin.RecoveryChannel;
import com.jspark.pw3_attendant.repository.admin.AdminAccountRepository;
import com.jspark.pw3_attendant.repository.admin.AdminAccountRecoveryRepository;
import com.jspark.pw3_attendant.repository.admin.AdminRefreshTokenRepository;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class SuperAdminAccountManagementIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired AdminAccountRepository accounts;
    @Autowired AdminAccountRecoveryRepository recoveries;
    @Autowired AdminRefreshTokenRepository tokens;
    @Autowired PasswordEncoder encoder;
    private AdminAccount root;
    private AdminAccount target;
    private String rootToken;

    @BeforeEach
    void setup() throws Exception {
        recoveries.deleteAll();
        tokens.deleteAll();
        // Approval has a self-referencing FK; delete children first.
        accounts.findAll().stream().filter(a -> a.getApprovedBy() != null).forEach(accounts::delete);
        accounts.deleteAll();
        root = accounts.save(AdminAccount.superAdmin("root", encoder.encode("root-password"),
                "슈퍼어드민", "root@example.com", "01000000000"));
        target = AdminAccount.pending("target", encoder.encode("old-password"),
                "관리자", "target@example.com", "01011111111");
        target.approve(root);
        target = accounts.save(target);
        rootToken = login("root", "root-password").get("accessToken").asText();
    }

    @Test
    void updatesProfileAndKeepsUsernamePasswordApprovalAndLogin() throws Exception {
        JsonNode session = login("target", "old-password");
        update(target.getId(), rootToken, " 새이름 ", "New@Example.com", "010-2222-3333")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("새이름"))
                .andExpect(jsonPath("$.email").value("new@example.com"))
                .andExpect(jsonPath("$.phone").value("01022223333"))
                .andExpect(jsonPath("$.username").value("target"));
        AdminAccount updated = accounts.findById(target.getId()).orElseThrow();
        assertEquals("새이름", updated.getName());
        assertEquals(target.getApprovalStatus(), updated.getApprovalStatus());
        refresh(session).andExpect(status().isOk());
        login("target", "old-password");
    }

    @Test
    void rejectsInvalidOrDuplicateProfile() throws Exception {
        update(target.getId(), rootToken, "이름", "ROOT@example.com", "01022223333")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
        update(target.getId(), rootToken, " ", "a@example.com", "01022223333").andExpect(status().isBadRequest());
        update(target.getId(), rootToken, "이름", "not-an-email", "01022223333").andExpect(status().isBadRequest());
        update(target.getId(), rootToken, "이름", "a@example.com", "123").andExpect(status().isBadRequest());
        update(target.getId(), rootToken, "이름", "target@example.com", "01022223333").andExpect(status().isOk());
    }

    @Test
    void deletesAccountWithItsSessionsAndRecoveryCodes() throws Exception {
        JsonNode session = login("target", "old-password");
        recoveries.save(AdminAccountRecovery.passwordReset(target,
                RecoveryChannel.EMAIL, encoder.encode("123456"), LocalDateTime.now().plusMinutes(10)));
        remove(target.getId(), rootToken).andExpect(status().isNoContent()).andExpect(content().string(""));
        assertFalse(accounts.existsById(target.getId()));
        assertEquals(0, recoveries.count());
        assertTrue(accounts.existsById(root.getId()));
        refresh(session).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(mapper.writeValueAsBytes(Map.of("username", "target", "password", "old-password"))))
                .andExpect(status().isUnauthorized());
        // 슈퍼어드민의 로그인은 영향을 받지 않고, 이미 삭제한 계정은 404가 된다.
        remove(target.getId(), rootToken).andExpect(status().isNotFound());
        login("root", "root-password");
    }

    @Test
    void deletesPendingAndRejectedAccounts() throws Exception {
        for (boolean reject : new boolean[]{false, true}) {
            AdminAccount account = AdminAccount.pending("pending" + reject, encoder.encode("old-password"),
                    "대기 관리자", "pending" + reject + "@example.com", "01022222222");
            if (reject) account.reject(root, "거절");
            account = accounts.save(account);
            remove(account.getId(), rootToken).andExpect(status().isNoContent());
            assertFalse(accounts.existsById(account.getId()));
        }
    }

    @Test
    void superAdminAccountsCannotBeUpdatedOrDeleted() throws Exception {
        update(root.getId(), rootToken, "이름", "a@example.com", "01022223333").andExpect(status().isBadRequest());
        remove(root.getId(), rootToken).andExpect(status().isBadRequest());
        assertEquals("슈퍼어드민", accounts.findById(root.getId()).orElseThrow().getName());
    }

    @Test
    void onlyApprovedSuperAdminCanUpdateOrDelete() throws Exception {
        String token = login("target", "old-password").get("accessToken").asText();
        update(target.getId(), token, "이름", "a@example.com", "01022223333").andExpect(status().isForbidden());
        remove(target.getId(), token).andExpect(status().isForbidden());
        mvc.perform(delete("/api/super-admin/admins/{id}", target.getId())).andExpect(status().isUnauthorized());
        // 토큰의 권한이 아니라 DB의 권한을 확인한다.
        mvc.perform(delete("/api/super-admin/admins/{id}", target.getId())
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                        .jwt(jwt -> jwt.subject(target.getId().toString()))
                        .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SUPER_ADMIN_REQUIRED"));
        assertEquals("관리자", accounts.findById(target.getId()).orElseThrow().getName());
    }

    private ResultActions update(Long id, String token, String name, String email, String phone) throws Exception {
        return mvc.perform(patch("/api/super-admin/admins/{id}", id).header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(mapper.writeValueAsBytes(Map.of("name", name, "email", email, "phone", phone))));
    }

    private ResultActions remove(Long id, String token) throws Exception {
        return mvc.perform(delete("/api/super-admin/admins/{id}", id).header("Authorization", "Bearer " + token));
    }

    private ResultActions refresh(JsonNode session) throws Exception {
        return mvc.perform(post("/api/auth/refresh").contentType("application/json")
                .content(mapper.writeValueAsBytes(Map.of("refreshToken", session.get("refreshToken").asText()))));
    }

    private JsonNode login(String username, String password) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(mapper.writeValueAsBytes(Map.of("username", username, "password", password))))
                .andExpect(status().isOk()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }
}
