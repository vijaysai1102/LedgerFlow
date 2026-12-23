package com.ledgerflow.banking.identity;

import com.ledgerflow.banking.support.BankingApi;
import com.ledgerflow.banking.support.BankingApi.Response;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class AuthenticationIT extends IntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JwtEncoder jwtEncoder;

    @Test
    void registrationStoresOnlyAPasswordHashAndGrantsOnlyTheCustomerRole() {
        String email = BankingApi.uniqueEmail();
        Response response = register(email, BankingApi.PASSWORD).expect(201);

        assertThat(response.body().path("user").path("roles")).hasSize(1);
        assertThat(response.body().path("user").path("roles").get(0).asText()).isEqualTo("CUSTOMER");
        String stored = jdbc.sql("SELECT password_hash FROM users WHERE email = :email").param("email", email)
                .query(String.class).single();
        assertThat(stored).startsWith("$2").doesNotContain(BankingApi.PASSWORD);
    }

    @Test
    void registrationRefusesARoleSuppliedByTheClient() {
        api.call(HttpMethod.POST, "/api/v1/auth/register", null, Map.of("email", BankingApi.uniqueEmail(),
                "password", BankingApi.PASSWORD, "fullName", "Mallory", "roles", List.of("ADMIN")), null)
                .expectCode(400, "MALFORMED_REQUEST");
    }

    @Test
    void duplicateEmailIsRefusedRegardlessOfCase() {
        String email = BankingApi.uniqueEmail();
        register(email, BankingApi.PASSWORD).expect(201);
        register(email.toUpperCase(java.util.Locale.ROOT), BankingApi.PASSWORD)
                .expectCode(409, "EMAIL_ALREADY_REGISTERED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"short1", "no-digits-here", "1234567890123"})
    void weakPasswordsAreRefused(String password) {
        Response response = register(BankingApi.uniqueEmail(), password).expectCode(400, "VALIDATION_FAILED");
        assertThat(response.body().path("errors").get(0).path("field").asText()).isEqualTo("password");
    }

    @Test
    void repeatedFailuresLockTheAccountEvenForTheRightPassword() {
        Session user = api.newCustomer();
        for (int attempt = 0; attempt < 5; attempt++) {
            login(user.email(), "wrong-password-1").expectCode(401, "INVALID_CREDENTIALS");
        }
        login(user.email(), BankingApi.PASSWORD).expectCode(401, "INVALID_CREDENTIALS");
    }

    @Test
    void refreshRotatesTheTokenAndReuseRevokesTheWholeFamily() throws Exception {
        Cookie first = refreshCookie(register(BankingApi.uniqueEmail(), BankingApi.PASSWORD).expect(201));
        assertThat(first.isHttpOnly()).isTrue();
        assertThat(first.getAttribute("SameSite")).isEqualTo("Strict");

        Cookie second = refreshCookie(refresh(first).expect(200));
        assertThat(second.getValue()).isNotEqualTo(first.getValue());

        refresh(first).expectCode(401, "INVALID_REFRESH_TOKEN");
        refresh(second).expectCode(401, "INVALID_REFRESH_TOKEN");
    }

    @Test
    void logoutRevokesTheRefreshToken() throws Exception {
        Cookie cookie = refreshCookie(register(BankingApi.uniqueEmail(), BankingApi.PASSWORD).expect(201));
        assertThat(mvc.perform(post("/api/v1/auth/logout").cookie(cookie)).andReturn().getResponse().getStatus())
                .isEqualTo(204);
        refresh(cookie).expectCode(401, "INVALID_REFRESH_TOKEN");
    }

    @Test
    void expiredRefreshTokenIsRefused() throws Exception {
        Response registered = register(BankingApi.uniqueEmail(), BankingApi.PASSWORD).expect(201);
        jdbc.sql("UPDATE refresh_tokens SET expires_at = now() - interval '1 second' WHERE user_id = :id")
                .param("id", UUID.fromString(registered.body().path("user").path("id").asText())).update();
        refresh(refreshCookie(registered)).expectCode(401, "INVALID_REFRESH_TOKEN");
    }

    @Test
    void refreshWithoutACookieIsUnauthorized() {
        api.post(null, "/api/v1/auth/refresh", null).expectCode(401, "INVALID_REFRESH_TOKEN");
    }

    @Test
    void rolesInsideATokenAreIgnoredInFavourOfTheDatabase() {
        Session customer = api.newCustomer();
        String tokenClaimingAdmin = sign(customer.userId(), Instant.now().plusSeconds(60));
        Session forged = new Session(customer.userId(), customer.email(), tokenClaimingAdmin);
        api.get(forged, "/api/v1/users/me").expect(200);
        api.get(forged, "/api/v1/admin/users").expectCode(403, "FORBIDDEN");
    }

    @Test
    void missingExpiredAndTamperedTokensAreUnauthorized() {
        Session customer = api.newCustomer();
        api.get(null, "/api/v1/accounts").expectCode(401, "UNAUTHENTICATED");
        String expired = sign(customer.userId(), Instant.now().minusSeconds(300));
        api.get(new Session(customer.userId(), customer.email(), expired), "/api/v1/accounts").expect(401);
        String tampered = customer.token().substring(0, customer.token().length() - 4) + "AAAA";
        api.get(new Session(customer.userId(), customer.email(), tampered), "/api/v1/accounts").expect(401);
    }

    @Test
    void profileCanBeReadAndUpdated() {
        Session user = api.newCustomer();
        api.patch(user, "/api/v1/users/me", Map.of("fullName", "New Name", "phone", "+1 555 0100")).expect(200);
        Response profile = api.get(user, "/api/v1/users/me").expect(200);
        assertThat(profile.text("fullName")).isEqualTo("New Name");
        assertThat(profile.text("phone")).isEqualTo("+1 555 0100");
        api.patch(user, "/api/v1/users/me", Map.of("fullName", " ")).expectCode(400, "VALIDATION_FAILED");
    }

    @Test
    void passwordChangeNeedsTheCurrentPasswordAndEndsSessions() throws Exception {
        String email = BankingApi.uniqueEmail();
        Response registered = register(email, BankingApi.PASSWORD).expect(201);
        Session user = api.login(email);
        api.post(user, "/api/v1/users/me/password", Map.of("currentPassword", "wrong-password-1",
                "newPassword", "brand-new-pass-9")).expectCode(422, "CURRENT_PASSWORD_INCORRECT");
        api.post(user, "/api/v1/users/me/password", Map.of("currentPassword", BankingApi.PASSWORD,
                "newPassword", "brand-new-pass-9")).expect(204);
        login(email, BankingApi.PASSWORD).expect(401);
        login(email, "brand-new-pass-9").expect(200);
        refresh(refreshCookie(registered)).expect(401);
    }

    private Response register(String email, String password) {
        return api.post(null, "/api/v1/auth/register",
                Map.of("email", email, "password", password, "fullName", "Test Customer"));
    }

    private Response login(String email, String password) {
        return api.post(null, "/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    private Response refresh(Cookie cookie) throws Exception {
        return api.toResponse(mvc.perform(post("/api/v1/auth/refresh").cookie(cookie)).andReturn().getResponse());
    }

    private static Cookie refreshCookie(Response response) {
        return response.raw().getCookie(AuthController.REFRESH_COOKIE);
    }

    private String sign(UUID userId, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("ledgerflow").subject(userId.toString())
                .issuedAt(expiresAt.minusSeconds(60)).expiresAt(expiresAt).claim("roles", List.of("ADMIN")).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
