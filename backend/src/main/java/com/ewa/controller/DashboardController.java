package com.ewa.controller;

import com.ewa.dto.DashboardDtos;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.DashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;
    private final SecurityContextHelper securityContextHelper;

    public DashboardController(DashboardService dashboardService, SecurityContextHelper securityContextHelper) {
        this.dashboardService = dashboardService;
        this.securityContextHelper = securityContextHelper;
    }

    @GetMapping("/stats")
    public DashboardDtos.DashboardStatsDto stats() {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return dashboardService.getStats(user.organizationId());
    }
}
