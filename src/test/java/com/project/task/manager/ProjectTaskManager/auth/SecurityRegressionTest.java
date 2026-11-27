package com.project.task.manager.ProjectTaskManager.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.task.manager.ProjectTaskManager.repository.UserRepository;
import com.project.task.manager.ProjectTaskManager.security.AuthCookies;
import com.project.task.manager.ProjectTaskManager.security.JwtService;
import com.project.task.manager.ProjectTaskManager.service.TokenService;
import com.project.task.manager.ProjectTaskManager.web.error.UnauthorizedException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("tc")
class SecurityRegressionTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired UserRepository users;
    @Autowired Clock clock;
    @Value("${app.jwt.secret}") String secret;

    @BeforeEach @AfterEach void clean() {
        for (String table : List.of("comments", "tasks", "project_members", "projects", "refresh_tokens", "users"))
            jdbc.update("DELETE FROM " + table);
    }
    String json(Object value) throws Exception { return mapper.writeValueAsString(value); }
    JsonNode body(MvcResult result) throws Exception { return mapper.readTree(result.getResponse().getContentAsString()); }
    Cookie cookie(Cookie[] cookies, String name) { return Arrays.stream(cookies).filter(c -> c.getName().equals(name)).findFirst().orElseThrow(); }
    Cookie[] login() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("displayName", "Alice", "email", "alice@example.com", "password", "password123"))))
            .andExpect(status().isCreated());
        return mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("email", "alice@example.com", "password", "password123"))))
            .andExpect(status().isOk()).andReturn().getResponse().getCookies();
    }

    @Test void refreshRotatesOnceAndIssuesWorkingCookies() throws Exception {
        Cookie old = cookie(login(), "refresh_token");
        var response = mvc.perform(post("/api/auth/refresh").cookie(old).with(csrf()))
            .andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(response.getCookie("refresh_token").getValue()).isNotEqualTo(old.getValue());
        mvc.perform(get("/api/users/me").cookie(response.getCookie("access_token"))).andExpect(status().isOk());
        mvc.perform(post("/api/auth/refresh").cookie(old).with(csrf())).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post("/api/auth/refresh").cookie(response.getCookie("refresh_token")).with(csrf())).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Long.class)).isEqualTo(1);
    }

    @Test void simultaneousRefreshHasExactlyOneWinner() throws Exception {
        String raw = cookie(login(), "refresh_token").getValue();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> rotate = () -> {
                barrier.await(10, TimeUnit.SECONDS);
                try { tokens.rotateRefreshToken(raw); return true; }
                catch (UnauthorizedException ex) { return false; }
            };
            var a = pool.submit(rotate); var b = pool.submit(rotate);
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Long.class)).isEqualTo(1);
    }

    @Test void expiredRefreshIsDeletedAndCleanupRemovesAbandonedTokens() throws Exception {
        Cookie refresh = cookie(login(), "refresh_token");
        jdbc.update("UPDATE refresh_tokens SET expires_at = '2000-01-01'");
        mvc.perform(post("/api/auth/refresh").cookie(refresh).with(csrf())).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Long.class)).isZero();
        tokens.issueTokens(users.findByEmail("alice@example.com").orElseThrow().getId());
        jdbc.update("UPDATE refresh_tokens SET expires_at = '2000-01-01'");
        tokens.deleteExpiredTokens();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Long.class)).isZero();
    }

    @Test void logoutWithOnlyRefreshRevokesEveryDeviceImmediately() throws Exception {
        Cookie[] first = login();
        var user = users.findByEmail("alice@example.com").orElseThrow();
        var second = tokens.issueTokens(user.getId());
        var result = mvc.perform(post("/api/auth/logout").cookie(cookie(first, "refresh_token")).with(csrf()))
            .andExpect(status().isNoContent()).andReturn();
        assertThat(result.getResponse().getCookie("access_token").getMaxAge()).isZero();
        assertThat(result.getResponse().getCookie("refresh_token").getMaxAge()).isZero();
        for (Cookie access : List.of(cookie(first, "access_token"), new Cookie("access_token", second.accessToken()))) {
            mvc.perform(get("/api/users/me").cookie(access)).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie("refresh_token", second.refreshToken())).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/logout").with(csrf())).andExpect(status().isNoContent());
    }

    @Test void missingRefreshIsJson401() throws Exception {
        mvc.perform(post("/api/auth/refresh").with(csrf())).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test void missingOrInvalidCsrfRejectsEveryMutationMethod() throws Exception {
        Cookie access = cookie(login(), "access_token");
        for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
            mvc.perform(request(org.springframework.http.HttpMethod.valueOf(method), "/api/projects/1").cookie(access))
                .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/auth/logout").cookie(access).header("Origin", "https://attacker.example"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").cookie(access).with(csrf().useInvalidToken())).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/refresh")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/login")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/register")).andExpect(status().isForbidden());
    }

    @Test void invalidAndExpiredAccessTokensAreRejected() throws Exception {
        Cookie[] session = login();
        var user = users.findByEmail("alice@example.com").orElseThrow();
        var past = new JwtService(secret, 60, Clock.offset(clock, Duration.ofHours(-1)));
        for (String value : List.of("not-a-jwt", past.generateAccessToken(user.getId(), user.getEmail(), user.getAuthVersion()))) {
            mvc.perform(get("/api/users/me").cookie(new Cookie("access_token", value))).andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/users/me").cookie(cookie(session, "access_token"))).andExpect(status().isOk());
    }

    @Test void secureCookiesAndSecretValidation() {
        var response = new MockHttpServletResponse();
        new AuthCookies(true).set(response, "access_token", "test", 900);
        assertThat(response.getHeader("Set-Cookie")).contains("Secure", "HttpOnly", "SameSite=Lax", "Path=/");
        for (String bad : List.of("", "short", "change-me-in-production-must-be-at-least-32-chars")) {
            assertThatIllegalArgumentException().isThrownBy(() -> new JwtService(bad, 900, clock));
        }
    }

    @Test void passwordByteLimitAndMissingParameterReturn400() throws Exception {
        Cookie access = cookie(login(), "access_token");
        mvc.perform(get("/api/users/lookup").cookie(access)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        for (String password : List.of("a".repeat(73), "я".repeat(37))) {
            mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("displayName", "Bob", "email", "bob@example.com", "password", password))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.password").exists());
        }
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("displayName", "Bob", "email", "bob@example.com", "password", "я".repeat(36)))))
            .andExpect(status().isCreated());
    }

    @Test void versionsPreventStaleEditsAndTimestampsMatchPersistedValues() throws Exception {
        Cookie access = cookie(login(), "access_token");
        JsonNode project = body(mvc.perform(post("/api/projects").cookie(access).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", "Before")))).andExpect(status().isCreated()).andReturn());
        String base = "/api/projects/" + project.get("id").asLong();
        for (int status : List.of(428, 412, 200)) {
            var request = put(base).cookie(access).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "After")));
            if (status != 428) request.header("If-Match", status == 412 ? "\"99\"" : "\"0\"");
            mvc.perform(request).andExpect(status().is(status));
        }
        JsonNode task = body(mvc.perform(post(base + "/tasks").cookie(access).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("title", "Before")))).andExpect(status().isCreated()).andReturn());
        String taskUrl = base + "/tasks/" + task.get("id").asLong();
        JsonNode update = body(mvc.perform(put(taskUrl).cookie(access).with(csrf()).header("If-Match", "\"0\"")
            .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("title", "After", "priority", "HIGH"))))
            .andExpect(status().isOk()).andReturn());
        JsonNode fetched = body(mvc.perform(get(taskUrl).cookie(access)).andExpect(status().isOk()).andReturn());
        assertThat(update.get("updatedAt")).isEqualTo(fetched.get("updatedAt"));
        assertThat(update.get("version").asLong()).isEqualTo(1);
        mvc.perform(patch(taskUrl + "/status").cookie(access).with(csrf()).header("If-Match", "\"0\"")
            .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", "DONE")))).andExpect(status().isPreconditionFailed());
        mvc.perform(delete(taskUrl).cookie(access).with(csrf()).header("If-Match", "\"0\"")).andExpect(status().isPreconditionFailed());
    }

    @Test void probesArePublicButMetricsAreNotExposed() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }
}
