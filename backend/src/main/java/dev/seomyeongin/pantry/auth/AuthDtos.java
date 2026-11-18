package dev.seomyeongin.pantry.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record SignupRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72, message = "비밀번호는 8~72자로 입력해 주세요") String password,
            @NotBlank @Size(max = 50) String displayName) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record HouseholdRef(Long id, String name) {}

    public record MeResponse(Long id, String email, String displayName, HouseholdRef household) {}
}
