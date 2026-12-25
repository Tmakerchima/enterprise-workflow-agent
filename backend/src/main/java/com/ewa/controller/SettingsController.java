package com.ewa.controller;

import com.ewa.config.AppProperties;
import com.ewa.domain.entity.SystemPolicy;
import com.ewa.dto.SettingsDtos;
import com.ewa.notification.DemoNotificationAdapter;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.SystemPolicyService;
import jakarta.validation.Valid;
import org.springframework.core.env.Environment;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/v1/settings")
public class SettingsController {

    private final AppProperties appProperties;
    private final Environment environment;
    private final SystemPolicyService systemPolicyService;
    private final SecurityContextHelper securityContextHelper;

    public SettingsController(
            AppProperties appProperties,
            Environment environment,
            SystemPolicyService systemPolicyService,
            SecurityContextHelper securityContextHelper
    ) {
        this.appProperties = appProperties;
        this.environment = environment;
        this.systemPolicyService = systemPolicyService;
        this.securityContextHelper = securityContextHelper;
    }

    @GetMapping("/runtime")
    public SettingsDtos.RuntimeStatusDto runtime() {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        SystemPolicy policy = systemPolicyService.getOrCreate(user.organizationId());

        String[] active = environment.getActiveProfiles();
        String activeProfile = active.length > 0 ? String.join(",", active) : "local";
        String jdbcUrl = environment.getProperty("spring.datasource.url", "");
        String databaseMode;
        if (jdbcUrl.contains("postgresql")) {
            databaseMode = "POSTGRESQL_16";
        } else if (jdbcUrl.contains("h2:mem")) {
            databaseMode = "H2_MEMORY_POSTGRESQL_COMPAT";
        } else {
            databaseMode = "H2_FILE_POSTGRESQL_COMPAT";
        }

        boolean openAiActive = appProperties.getLlm().isOpenAiActive();
        String configuredMode = appProperties.getLlm().getMode();
        String effectiveMode = appProperties.getLlm().resolveActiveMode();
        String fallbackReason = openAiActive
                ? null
                : ("demo".equalsIgnoreCase(configuredMode)
                ? "EWA_LLM_MODE=demo explicitly configured; using DemoDeterministicLlmGateway"
                : "No EWA_LLM_API_KEY configured; using explicit DemoDeterministicLlmGateway");

        List<String> allowedExts = Arrays.stream(appProperties.getStorage().getAllowedExtensions().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        return new SettingsDtos.RuntimeStatusDto(
                activeProfile,
                databaseMode,
                configuredMode,
                effectiveMode,
                appProperties.getLlm().resolveActiveModel(),
                !openAiActive,
                fallbackReason,
                DemoNotificationAdapter.ADAPTER_MODE,
                true,
                appProperties.getStorage().getUploadDir(),
                appProperties.getStorage().getMaxFileSizeBytes() / (1024L * 1024L),
                allowedExts,
                policy.getRateLimitPerMinute(),
                "UP"
        );
    }

    @GetMapping("/policies")
    public SettingsDtos.SystemPolicyDto getPolicies() {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return systemPolicyService.getDto(user.organizationId());
    }

    @PutMapping("/policies")
    @PreAuthorize("hasRole('ADMIN')")
    public SettingsDtos.SystemPolicyDto updatePolicies(
            @Valid @RequestBody SettingsDtos.UpdateSystemPolicyRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return systemPolicyService.update(user, request);
    }
}
