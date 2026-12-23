package com.ledgerflow.banking.identity;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class UserAuthentication extends AbstractAuthenticationToken {

    private static final String ROLE_PREFIX = "ROLE_";
    private final transient AuthenticatedUser user;

    UserAuthentication(AuthenticatedUser user) {
        super(user.roles().stream().map(role -> new SimpleGrantedAuthority(ROLE_PREFIX + role.name())).toList());
        this.user = user;
        super.setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public AuthenticatedUser getPrincipal() {
        return user;
    }
}
