package com.jspark.pw3_attendant.service.auth;

import com.jspark.pw3_attendant.common.exception.ApiException;
import com.jspark.pw3_attendant.domain.admin.AdminAccount;
import com.jspark.pw3_attendant.domain.admin.AdminRole;
import com.jspark.pw3_attendant.domain.admin.ApprovalStatus;
import com.jspark.pw3_attendant.repository.admin.AdminAccountRepository;
import com.jspark.pw3_attendant.repository.admin.AdminAccountRecoveryRepository;
import com.jspark.pw3_attendant.repository.admin.AdminRefreshTokenRepository;
import java.time.LocalDateTime;
import com.jspark.pw3_attendant.service.auth.dto.AdminAccountResponse;
import com.jspark.pw3_attendant.service.auth.dto.UpdateAdminRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminManagementService {

    private final AdminAccountRepository adminAccountRepository;
    private final AdminRefreshTokenRepository refreshTokenRepository;
    private final AdminAccountRecoveryRepository recoveryRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public void resetPassword(Long targetId, Long superAdminId, String newPassword) {
        requireSuperAdmin(superAdminId);
        AdminAccount target = requireOrdinaryAdmin(targetId, "INVALID_PASSWORD_RESET_TARGET",
                "일반 관리자 계정만 비밀번호를 초기화할 수 있습니다.");
        target.changePassword(passwordEncoder.encode(newPassword));
        // Refresh-token bulk revocation clears the persistence context.
        // Flush first so the password change cannot be detached and lost.
        adminAccountRepository.saveAndFlush(target);
        LocalDateTime now = LocalDateTime.now();
        refreshTokenRepository.revokeAllByAdminId(targetId, now);
        recoveryRepository.consumeUnusedPasswordResets(targetId, now);
    }

    @Transactional
    public AdminAccountResponse update(Long targetId, Long superAdminId, UpdateAdminRequest request) {
        requireSuperAdmin(superAdminId);
        AdminAccount target = requireOrdinaryAdmin(targetId, "INVALID_UPDATE_TARGET",
                "일반 관리자 계정만 수정할 수 있습니다.");
        String email = AuthService.normalizeEmail(request.email());
        if (adminAccountRepository.existsByEmailAndIdNot(email, targetId)) {
            throw emailAlreadyExists();
        }
        target.updateProfile(request.name().trim(), email, AuthService.normalizePhone(request.phone()));
        try {
            return AdminAccountResponse.from(adminAccountRepository.saveAndFlush(target));
        } catch (DataIntegrityViolationException exception) {
            throw emailAlreadyExists();
        }
    }

    @Transactional
    public void delete(Long targetId, Long superAdminId) {
        requireSuperAdmin(superAdminId);
        AdminAccount target = requireOrdinaryAdmin(targetId, "INVALID_DELETE_TARGET",
                "일반 관리자 계정만 삭제할 수 있습니다.");
        refreshTokenRepository.deleteAllByAdminId(targetId);
        recoveryRepository.deleteAllByAdminId(targetId);
        adminAccountRepository.delete(target);
    }

    @Transactional(readOnly = true)
    public List<AdminAccountResponse> findByStatus(ApprovalStatus status) {
        return adminAccountRepository.findAllByApprovalStatusOrderByCreatedAtAsc(status).stream()
                .map(AdminAccountResponse::from)
                .toList();
    }

    @Transactional
    public AdminAccountResponse approve(Long targetId, Long superAdminId) {
        AdminAccount superAdmin = requireSuperAdmin(superAdminId);
        AdminAccount target = requireTargetAdmin(targetId);
        ensurePending(target);
        target.approve(superAdmin);
        return AdminAccountResponse.from(target);
    }

    @Transactional
    public AdminAccountResponse reject(Long targetId, Long superAdminId, String reason) {
        AdminAccount superAdmin = requireSuperAdmin(superAdminId);
        AdminAccount target = requireTargetAdmin(targetId);
        ensurePending(target);
        target.reject(superAdmin, reason.trim());
        return AdminAccountResponse.from(target);
    }

    private AdminAccount requireSuperAdmin(Long id) {
        AdminAccount account = adminAccountRepository.findById(id)
                .orElseThrow(() -> notFound(id));
        if (account.getRole() != AdminRole.SUPER_ADMIN
                || account.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "SUPER_ADMIN_REQUIRED", "승인된 슈퍼어드민만 처리할 수 있습니다.");
        }
        return account;
    }

    private AdminAccount requireTargetAdmin(Long id) {
        return requireOrdinaryAdmin(id, "INVALID_APPROVAL_TARGET", "일반 관리자 계정만 승인 처리할 수 있습니다.");
    }

    private AdminAccount requireOrdinaryAdmin(Long id, String code, String message) {
        AdminAccount account = adminAccountRepository.findById(id)
                .orElseThrow(() -> notFound(id));
        if (account.getRole() != AdminRole.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
        return account;
    }

    private void ensurePending(AdminAccount account) {
        if (account.getApprovalStatus() != ApprovalStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "ADMIN_NOT_PENDING", "승인 대기 중인 계정만 처리할 수 있습니다.");
        }
    }

    private ApiException emailAlreadyExists() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "이미 사용 중인 이메일입니다.");
    }

    private ApiException notFound(Long id) {
        return new ApiException(HttpStatus.NOT_FOUND, "ADMIN_NOT_FOUND", "관리자 계정을 찾을 수 없습니다: " + id);
    }
}
