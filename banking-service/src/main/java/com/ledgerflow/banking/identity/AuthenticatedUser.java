package com.ledgerflow.banking.identity;

import java.util.Set;
import java.util.UUID;

public record AuthenticatedUser(UUID id, String email, Set<RoleName> roles) {
}
