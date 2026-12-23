package com.ledgerflow.banking.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerflow.banking.identity.RoleName;
import com.ledgerflow.banking.identity.User;
import com.ledgerflow.banking.identity.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Talks to the application the way a client does: JSON over HTTP with a bearer token. */
@TestComponent
public class BankingApi {

    public static final String PASSWORD = "correct-horse-7";

    private final MockMvc mvc;
    private final ObjectMapper json;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    BankingApi(MockMvc mvc, ObjectMapper json, UserRepository users, PasswordEncoder passwordEncoder) {
        this.mvc = mvc;
        this.json = json;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    public record Response(int status, JsonNode body, MockHttpServletResponse raw) {

        public String text(String field) {
            return body.path(field).asText();
        }

        public Response expect(int expectedStatus) {
            assertThat(status).as("status of %s", body).isEqualTo(expectedStatus);
            return this;
        }

        public Response expectCode(int expectedStatus, String code) {
            expect(expectedStatus);
            assertThat(text("code")).isEqualTo(code);
            return this;
        }
    }

    public record Session(UUID userId, String email, String token) {
    }

    public record TestAccount(UUID id, String number) {
    }

    public Session newCustomer() {
        String email = uniqueEmail();
        Response response = call(HttpMethod.POST, "/api/v1/auth/register", null, Map.of("email", email,
                "password", PASSWORD, "fullName", "Test Customer"), null).expect(201);
        return toSession(response);
    }

    public Session newStaff(RoleName role) {
        String email = uniqueEmail();
        users.saveAndFlush(new User(email, passwordEncoder.encode(PASSWORD), "Test " + role, null, Set.of(role),
                Instant.now()));
        return login(email);
    }

    public Session login(String email) {
        return toSession(call(HttpMethod.POST, "/api/v1/auth/login", null,
                Map.of("email", email, "password", PASSWORD), null).expect(200));
    }

    public TestAccount openAccount(Session session, String openingBalance) {
        Response account = post(session, "/api/v1/accounts", Map.of("type", "CHECKING", "nickname", "Main"))
                .expect(201);
        TestAccount opened = new TestAccount(UUID.fromString(account.text("id")), account.text("accountNumber"));
        if (new BigDecimal(openingBalance).signum() > 0) {
            deposit(session, opened, openingBalance).expect(201);
        }
        return opened;
    }

    public Response deposit(Session session, TestAccount account, String amount) {
        return money(session, "/api/v1/deposits", newKey(), Map.of("accountId", account.id(), "amount", amount));
    }

    public Response withdraw(Session session, TestAccount account, String amount) {
        return money(session, "/api/v1/withdrawals", newKey(), Map.of("accountId", account.id(), "amount", amount));
    }

    public Response transfer(Session session, TestAccount source, TestAccount destination, String amount) {
        return transfer(session, source, destination, amount, newKey());
    }

    public Response transfer(Session session, TestAccount source, TestAccount destination, String amount, String key) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sourceAccountId", source.id());
        body.put("destinationAccountNumber", destination.number());
        body.put("amount", amount);
        body.put("category", "OTHER");
        body.put("description", "Test transfer");
        return money(session, "/api/v1/transfers", key, body);
    }

    public BigDecimal balance(Session session, TestAccount account) {
        return new BigDecimal(get(session, "/api/v1/accounts/" + account.id() + "/balance").expect(200)
                .text("currentBalance"));
    }

    public Response money(Session session, String path, String key, Object body) {
        return call(HttpMethod.POST, path, session, body, key);
    }

    public Response get(Session session, String path) {
        return call(HttpMethod.GET, path, session, null, null);
    }

    public Response post(Session session, String path, Object body) {
        return call(HttpMethod.POST, path, session, body, null);
    }

    public Response patch(Session session, String path, Object body) {
        return call(HttpMethod.PATCH, path, session, body, null);
    }

    public Response call(HttpMethod method, String path, Session session, Object body, String idempotencyKey) {
        try {
            MockHttpServletRequestBuilder request = request(method, java.net.URI.create(path));
            if (session != null) {
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + session.token());
            }
            if (idempotencyKey != null) {
                request.header("Idempotency-Key", idempotencyKey);
            }
            if (body != null) {
                request.contentType(MediaType.APPLICATION_JSON)
                        .content(body instanceof String text ? text : json.writeValueAsString(body));
            }
            return toResponse(mvc.perform(request).andReturn().getResponse());
        } catch (Exception exception) {
            throw new IllegalStateException(method + " " + path + " could not be performed", exception);
        }
    }

    public Response toResponse(MockHttpServletResponse raw) throws Exception {
        String content = raw.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        boolean isJson = raw.getContentType() != null && raw.getContentType().contains("json");
        return new Response(raw.getStatus(), isJson ? json.readTree(content) : json.missingNode(), raw);
    }

    public static String newKey() {
        return UUID.randomUUID().toString();
    }

    public static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.test";
    }

    private static Session toSession(Response response) {
        JsonNode user = response.body().path("user");
        return new Session(UUID.fromString(user.path("id").asText()), user.path("email").asText(),
                response.text("accessToken"));
    }
}
