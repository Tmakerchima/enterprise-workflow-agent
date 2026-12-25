package com.ewa.controller;

import com.ewa.config.AppProperties;
import com.ewa.dto.AuthDtos;
import com.ewa.notification.DemoNotificationAdapter;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Instant;
import java.util.Arrays;

@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private final DataSource dataSource;
    private final Environment environment;
    private final AppProperties appProperties;

    public HealthController(DataSource dataSource, Environment environment, AppProperties appProperties) {
        this.dataSource = dataSource;
        this.environment = environment;
        this.appProperties = appProperties;
    }

    @GetMapping("/health")
    public AuthDtos.HealthResponse health() {
        String dbStatus = "UP";
        try (Connection conn = dataSource.getConnection()) {
            if (!conn.isValid(2)) {
                dbStatus = "DOWN";
            }
        } catch (Exception ex) {
            dbStatus = "DOWN";
        }
        String[] active = environment.getActiveProfiles();
        String profile = active.length > 0 ? String.join(",", active) : "local";

        return new AuthDtos.HealthResponse(
                "UP".equals(dbStatus) ? "UP" : "DEGRADED",
                "enterprise-workflow-agent",
                "1.0.0",
                dbStatus,
                profile,
                appProperties.getLlm().resolveActiveMode(),
                DemoNotificationAdapter.ADAPTER_MODE,
                Instant.now()
        );
    }
}
