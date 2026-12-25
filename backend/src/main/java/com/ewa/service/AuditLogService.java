package com.ewa.service;

import com.ewa.domain.entity.AuditLog;
import com.ewa.repository.AuditLogRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final SecurityContextHelper securityContextHelper;

    public AuditLogService(AuditLogRepository auditLogRepository, SecurityContextHelper securityContextHelper) {
        this.auditLogRepository = auditLogRepository;
        this.securityContextHelper = securityContextHelper;
    }

    public void record(
            String organizationId,
            String actorUsername,
            String actorRole,
            String action,
            String resourceType,
            String resourceId,
            String details
    ) {
        AuditLog log = new AuditLog();
        log.setOrganizationId(organizationId);
        log.setActorUsername(actorUsername != null ? actorUsername : "system");
        log.setActorRole(actorRole != null ? actorRole : "SYSTEM");
        log.setAction(action);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setDetails(details);
        log.setClientIp(resolveClientIp());
        log.setCreatedAt(Instant.now());
        auditLogRepository.save(log);
    }

    public void recordForCurrentUser(String action, String resourceType, String resourceId, String details) {
        AuthenticatedUser user = securityContextHelper.getCurrentUser().orElse(null);
        if (user == null) {
            return;
        }
        record(user.organizationId(), user.username(), user.role(), action, resourceType, resourceId, details);
    }

    private String resolveClientIp() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            HttpServletRequest req = servletAttrs.getRequest();
            String forwarded = req.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return req.getRemoteAddr();
        }
        return "internal";
    }
}
