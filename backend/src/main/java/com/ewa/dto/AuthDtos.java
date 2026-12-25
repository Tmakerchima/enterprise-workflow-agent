package com.ewa.dto;

import com.ewa.domain.enums.Role;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record HealthResponse(
            String status,
            String service,
            String version,
            String database,
            String profile,
            String llmMode,
            String notificationAdapterMode,
            Instant timestamp
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "username is required") String username,
            @NotBlank(message = "password is required") String password
    ) {
    }

    public record UserProfileDto(
            String id,
            String username,
            String displayName,
            String email,
            Role role,
            String organizationId,
            String organizationName
    ) {
    }

    public record LoginResponse(
            String accessToken,
            String tokenType,
            long expiresInMs,
            UserProfileDto user
    ) {
    }
}
