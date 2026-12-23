package com.ledgerflow.banking.identity;

import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.config.SecurityProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Public endpoints")
@SecurityRequirements
class AuthController {

    static final String REFRESH_COOKIE = "ledgerflow_refresh";
    static final int MAXIMUM_BCRYPT_BYTES = 72;
    private static final String COOKIE_PATH = "/api/v1/auth";

    private final AuthService authService;
    private final SecurityProperties properties;

    AuthController(AuthService authService, SecurityProperties properties) {
        this.authService = authService;
        this.properties = properties;
    }

    record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @StrongPassword String password,
            @NotBlank @Size(max = 120) String fullName,
            @Pattern(regexp = "\\+?[0-9 ()-]{7,20}", message = "must be a valid phone number") String phone) {
    }

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 200) String password) {
    }

    record SessionResponse(String accessToken, Instant expiresAt, UserProfile user) {
    }

    @PostMapping("/register")
    @Operation(summary = "Register a customer and start a session")
    ResponseEntity<SessionResponse> register(@Valid @RequestBody RegisterRequest request) {
        return session(HttpStatus.CREATED, authService.register(request.email(), request.password(),
                request.fullName(), request.phone()));
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in")
    ResponseEntity<SessionResponse> login(@Valid @RequestBody LoginRequest request) {
        return session(HttpStatus.OK, authService.login(request.email(), request.password()));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate the refresh token cookie and get a new access token")
    ResponseEntity<SessionResponse> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw ApiException.unauthorized("INVALID_REFRESH_TOKEN", "There is no active session");
        }
        return session(HttpStatus.OK, authService.refresh(refreshToken));
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the session's refresh tokens")
    ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            authService.logout(refreshToken);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString())
                .build();
    }

    private ResponseEntity<SessionResponse> session(HttpStatus status, IssuedTokens tokens) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE,
                        refreshCookie(tokens.refreshToken(), properties.refreshTokenTtl()).toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new SessionResponse(tokens.accessToken(), tokens.accessTokenExpiresAt(), tokens.user()));
    }

    private ResponseCookie refreshCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.refreshCookieSecure())
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }
}
