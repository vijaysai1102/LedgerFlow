package com.ledgerflow.banking.identity;

import com.ledgerflow.banking.audit.AuditAction;
import com.ledgerflow.banking.audit.AuditService;
import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.PageResponse;
import com.ledgerflow.banking.identity.RefreshToken.RevocationReason;
import java.time.Clock;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAdministrationService {

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final AuditService audit;
    private final Clock clock;

    UserAdministrationService(UserRepository users, RefreshTokenRepository refreshTokens, AuditService audit,
            Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserProfile> search(String search, int page, int size) {
        Sort newestFirst = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"));
        return PageResponse.from(users.search(search == null ? "" : search.strip(),
                PageRequest.of(page, size, newestFirst)), UserProfile::from);
    }

    @Transactional
    public UserProfile changeAccess(AuthenticatedUser admin, UUID userId, boolean enabled, Set<RoleName> roles) {
        if (admin.id().equals(userId)) {
            throw ApiException.unprocessable("CANNOT_CHANGE_OWN_ACCESS",
                    "Administrators cannot change their own access");
        }
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        user.changeAccess(enabled, roles, clock.instant());
        audit.record(admin.id(), admin.email(), AuditAction.USER_ACCESS_CHANGED, "USER", userId,
                "enabled=" + enabled + ", roles=" + new TreeSet<>(roles));
        UserProfile profile = UserProfile.from(user);
        refreshTokens.revokeAllForUser(userId, RevocationReason.ACCESS_CHANGED, clock.instant());
        return profile;
    }
}
