package com.sixmen.backend.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "회원가입 요청")
public record SignupRequest(
        @Schema(description = "사용자 이름", example = "홍길동") @NotBlank @Size(max = 50) String name,
        @Schema(description = "이메일 주소", example = "user@sixmen.com") @NotBlank @Email @Size(max = 255) String email,
        @NotBlank
        @Size(min = 8)
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$")
        @Schema(description = "비밀번호 (대소문자+숫자 포함 8자 이상)", example = "Pass1234") String password,
        @Schema(description = "비밀번호 확인 (password와 일치)", example = "Pass1234") @NotBlank String passwordConfirm,
        @Schema(description = "약관 동의 여부", example = "true") @NotNull @AssertTrue Boolean terms
) {

    @AssertTrue(message = "password and passwordConfirm must match")
    public boolean isPasswordConfirmed() {
        return password != null && password.equals(passwordConfirm);
    }
}
