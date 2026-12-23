package com.ledgerflow.banking.identity;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserProfile(UUID id, String email, String fullName, String phone, List<RoleName> roles,
        boolean enabled, Instant createdAt) {

    public static UserProfile from(User user) {
        return new UserProfile(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.getRoles().stream().sorted().toList(), user.isEnabled(), user.getCreatedAt());
    }
}
