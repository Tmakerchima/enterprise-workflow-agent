package com.ewa.service;

import com.ewa.common.ApiException;
import com.ewa.config.AppProperties;
import com.ewa.domain.entity.Organization;
import com.ewa.domain.entity.UserAccount;
import com.ewa.dto.AuthDtos;
import com.ewa.repository.OrganizationRepository;
import com.ewa.repository.UserAccountRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.JwtTokenProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserAccountRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AppProperties appProperties;
    private final AuditLogService auditLogService;

    public AuthService(
            UserAccountRepository userRepository,
            OrganizationRepository organizationRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            AppProperties appProperties,
            AuditLogService auditLogService
    ) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.appProperties = appProperties;
        this.auditLogService = auditLogService;
    }

    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request) {
        UserAccount user = userRepository.findByUsername(request.username().trim())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        "Invalid username or password"));

        if (!user.isActive() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Invalid username or password");
        }

        Organization org = organizationRepository.findById(user.getOrganizationId())
                .orElseThrow(() -> ApiException.notFound("Organization not found"));

        AuthenticatedUser principal = new AuthenticatedUser(
                user.getId(),
                user.getOrganizationId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole().name()
        );
        String token = jwtTokenProvider.generateToken(principal);

        auditLogService.record(
                user.getOrganizationId(),
                user.getUsername(),
                user.getRole().name(),
                "AUTH_LOGIN",
                "USER",
                user.getId(),
                "User logged in successfully"
        );

        return new AuthDtos.LoginResponse(
                token,
                "Bearer",
                appProperties.getSecurity().getJwtExpirationMs(),
                new AuthDtos.UserProfileDto(
                        user.getId(),
                        user.getUsername(),
                        user.getDisplayName(),
                        user.getEmail(),
                        user.getRole(),
                        org.getId(),
                        org.getName()
                )
        );
    }

    public AuthDtos.UserProfileDto getCurrentProfile(AuthenticatedUser principal) {
        UserAccount user = userRepository.findByIdAndOrganizationId(principal.userId(), principal.organizationId())
                .orElseThrow(() -> ApiException.notFound("User account not found"));
        Organization org = organizationRepository.findById(user.getOrganizationId())
                .orElseThrow(() -> ApiException.notFound("Organization not found"));
        return new AuthDtos.UserProfileDto(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getEmail(),
                user.getRole(),
                org.getId(),
                org.getName()
        );
    }
}
