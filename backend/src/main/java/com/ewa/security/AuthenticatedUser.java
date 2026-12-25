package com.ewa.security;

public record AuthenticatedUser(
        String userId,
        String organizationId,
        String username,
        String displayName,
        String role
) {
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }

    public boolean isAccountant() {
        return "ACCOUNTANT".equalsIgnoreCase(role);
    }
}
