package com.ledgerflow.banking.identity;

import com.ledgerflow.banking.audit.AuditAction;
import com.ledgerflow.banking.audit.AuditService;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.identity.RefreshToken.RevocationReason;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ProfileService {

    private static final String USER_ENTITY = "USER";

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final Clock clock;

    ProfileService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder,
            AuditService audit, Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserProfile get(UUID userId) {
        return UserProfile.from(require(userId));
    }

    @Transactional
    public UserProfile update(UUID userId, String fullName, String phone) {
        User user = require(userId);
        user.updateProfile(fullName, phone, clock.instant());
        audit.record(userId, user.getEmail(), AuditAction.PROFILE_UPDATED, USER_ENTITY, userId, null);
        return UserProfile.from(user);
    }

    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        User user = require(userId);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.unprocessable("CURRENT_PASSWORD_INCORRECT", "The current password is incorrect");
        }
        user.changePasswordHash(passwordEncoder.encode(newPassword), clock.instant());
        audit.record(userId, user.getEmail(), AuditAction.PASSWORD_CHANGED, USER_ENTITY, userId, null);
        refreshTokens.revokeAllForUser(userId, RevocationReason.PASSWORD_CHANGED, clock.instant());
    }

    private User require(UUID userId) {
        return users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
    }
}
