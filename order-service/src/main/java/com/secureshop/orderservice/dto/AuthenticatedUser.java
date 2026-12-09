package com.secureshop.orderservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AuthenticatedUser(
        UUID userId,
        String username,
        String email,
        List<String> roles,
        @JsonIgnore String rawToken
) {
    public AuthenticatedUser withRawToken(String token) {
        return new AuthenticatedUser(userId, username, email, normalizedRoleList(), token);
    }

    public Set<String> normalizedRoles() {
        if (roles == null) {
            return Set.of();
        }
        return roles.stream()
                .filter(Objects::nonNull)
                .map(r -> r.trim().toUpperCase(Locale.ROOT))
                .filter(r -> !r.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    private List<String> normalizedRoleList() {
        return normalizedRoles().stream().sorted().toList();
    }

    public boolean hasAnyRole(String... allowedRoles) {
        Set<String> current = normalizedRoles();
        for (String role : allowedRoles) {
            if (role != null && current.contains(role.trim().toUpperCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    public boolean isAdminOrOperator() {
        return hasAnyRole("ADMIN", "OPERADOR");
    }
}
