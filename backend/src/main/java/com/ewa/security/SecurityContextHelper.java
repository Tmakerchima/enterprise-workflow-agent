package com.ewa.security;

import com.ewa.common.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class SecurityContextHelper {

    public AuthenticatedUser requireCurrentUser() {
        return getCurrentUser()
                .orElseThrow(() -> ApiException.unauthorized("Authentication required"));
    }

    public Optional<AuthenticatedUser> getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    public void requireAnyRole(String... allowedRoles) {
        AuthenticatedUser user = requireCurrentUser();
        for (String role : allowedRoles) {
            if (role.equalsIgnoreCase(user.role())) {
                return;
            }
        }
        throw ApiException.forbidden("Role " + user.role() + " is not permitted for this operation");
    }
}
