package com.jspark.pw3_attendant.service.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateAdminRequest(
        @Schema(description = "관리자 이름", example = "홍길동")
        @NotBlank
        @Size(max = 50)
        String name,

        @Schema(description = "관리자 이메일. 저장 시 소문자로 정규화됩니다.", example = "admin@example.com")
        @NotBlank
        @Email(message = "올바른 이메일 형식이 아닙니다.")
        @Size(max = 254)
        String email,

        @Schema(description = "연락처. 숫자만 정규화하여 저장합니다.", example = "010-1234-5678")
        @NotBlank
        @Size(max = 20)
        @Pattern(regexp = "^[0-9+() -]+$", message = "올바른 연락처 형식이 아닙니다.")
        String phone
) {
}
