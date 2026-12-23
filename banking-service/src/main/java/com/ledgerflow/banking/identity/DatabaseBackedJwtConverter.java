package com.ledgerflow.banking.identity;

import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/** Takes only the identity from the token. Roles and enabled state come from the database on every request. */
@Component
public class DatabaseBackedJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserRepository users;

    DatabaseBackedJwtConverter(UserRepository users) {
        this.users = users;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt token) {
        return users.findById(UUID.fromString(token.getSubject()))
                .filter(User::isEnabled)
                .map(user -> new UserAuthentication(
                        new AuthenticatedUser(user.getId(), user.getEmail(), user.getRoles())))
                .orElseThrow(() -> new InvalidBearerTokenException("The user is not active"));
    }
}
