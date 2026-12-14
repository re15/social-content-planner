package com.contentplanner.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72, message = "must be between 8 and 72 characters") String password,
            @NotBlank @Size(max = 100) String displayName) {
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
    }

    public record SettingsRequest(@Size(min = 1, max = 100) String displayName, Boolean emailReminders) {
    }

    public record UserResponse(Long id, String email, String displayName, boolean emailReminders) {
        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.isEmailReminders());
        }
    }

    public record AuthResponse(String token, Instant expiresAt, UserResponse user) {
    }
}
