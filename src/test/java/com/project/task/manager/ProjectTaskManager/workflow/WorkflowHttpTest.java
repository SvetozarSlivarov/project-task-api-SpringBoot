package com.project.task.manager.ProjectTaskManager.workflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("tc")
class WorkflowHttpTest {

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);
        }
    }

    @LocalServerPort int port;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;

    private final List<ApiClient> clients = new ArrayList<>();

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM comments");
        jdbcTemplate.update("DELETE FROM tasks");
        jdbcTemplate.update("DELETE FROM project_members");
        jdbcTemplate.update("DELETE FROM projects");
        jdbcTemplate.update("DELETE FROM refresh_tokens");
        jdbcTemplate.update("DELETE FROM users");
    }

    @AfterEach
    void tearDown() {
        clients.forEach(client -> client.http.close());
        cleanDatabase();
    }

    @Test
    void csrfHandshakeUsesCookieAndHeaderOverRealHttp() throws Exception {
        ApiClient client = newClient();
        HttpResponse<String> response = client.send("GET", "/api/csrf", null);
        JsonNode csrf = assertResponse(response, 200);
        assertThat(csrf.get("headerName").asText()).isEqualTo("X-XSRF-TOKEN");
        assertThat(csrf.get("token").asText()).isNotBlank();
        assertThat(response.headers().allValues("Set-Cookie"))
            .anySatisfy(cookie -> assertThat(cookie).contains("XSRF-TOKEN=", "HttpOnly", "SameSite=Lax"));
        expect(client, "POST", "/api/auth/register", registration("Alice", "alice@example.com"), 201);
    }

    @Test
    void csrfTokenSurvivesAuthenticatedReadsAndMultipleMutations() throws Exception {
        ApiClient client = registerAndLogin("Alice", "alice@example.com");
        JsonNode csrf = expect(client, "GET", "/api/csrf", null, 200);
        expect(client, "GET", "/api/users/me", null, 200);
        expect(client, "GET", "/api/users/lookup?email=alice%40example.com", null, 200);
        HttpRequest createProject = HttpRequest.newBuilder(client.origin.resolve("/api/projects"))
            .header("Content-Type", "application/json")
            .header(csrf.get("headerName").asText(), csrf.get("token").asText())
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(Map.of("name", "Reusable CSRF"))))
            .build();
        JsonNode project = assertResponse(client.http.send(createProject, HttpResponse.BodyHandlers.ofString()), 201);
        String tasks = "/api/projects/" + project.get("id").asLong() + "/tasks";
        expect(client, "GET", "/api/users/me", null, 200);
        HttpRequest createTask = HttpRequest.newBuilder(client.origin.resolve(tasks))
            .header("Content-Type", "application/json")
            .header(csrf.get("headerName").asText(), csrf.get("token").asText())
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(Map.of("title", "Same token"))))
            .build();
        assertResponse(client.http.send(createTask, HttpResponse.BodyHandlers.ofString()), 201);
    }

    @Test
    void collaborationWorkflowRevokesAccessAndDeletesOnlyTheSelectedProject() throws Exception {
        ApiClient alice = registerAndLogin("Alice", "alice@example.com");
        ApiClient bob = registerAndLogin("Bob", "bob@example.com");
        ApiClient carol = registerAndLogin("Carol", "carol@example.com");
        long aliceId = me(alice).get("id").asLong();
        long bobId = me(bob).get("id").asLong();
        long carolId = me(carol).get("id").asLong();
        assertThat(List.of(alice.accessTokenValue(), bob.accessTokenValue(), carol.accessTokenValue())).doesNotHaveDuplicates();

        JsonNode project = expect(alice, "POST", "/api/projects", Map.of("name", "Apollo"), 201);
        long projectId = project.get("id").asLong();
        String base = "/api/projects/" + projectId;
        assertThat(project.get("ownerId").asLong()).isEqualTo(aliceId);
        assertThat(project.get("memberCount").asInt()).isEqualTo(1);
        assertThat(expect(alice, "GET", "/api/users/lookup?email=bob%40example.com", null, 200).get("id").asLong())
            .isEqualTo(bobId);
        addMember(alice, base, "bob@example.com");
        assertThat(expect(bob, "GET", "/api/projects", null, 200).get("content").get(0).get("id").asLong())
            .isEqualTo(projectId);

        long taskId = createTask(alice, base, Map.of("title", "Release API", "assigneeId", bobId,
            "priority", "HIGH", "dueDate", "2026-06-14"));
        String task = base + "/tasks/" + taskId;
        JsonNode updated = expect(bob, "PUT", task, Map.of("title", "Release API v1",
            "description", "Review 100% of endpoints", "priority", "HIGH", "assigneeId", bobId,
            "dueDate", "2026-06-14"), 200);
        assertThat(updated.get("createdById").asLong()).isEqualTo(aliceId);
        assertThat(updated.get("assigneeId").asLong()).isEqualTo(bobId);
        expect(bob, "PATCH", task + "/status", Map.of("status", "IN_PROGRESS"), 200);
        long commentId = expect(bob, "POST", task + "/comments", Map.of("content", "Ready for review"), 201)
            .get("id").asLong();
        String comment = task + "/comments/" + commentId;
        expect(bob, "PUT", comment, Map.of("content", "Review is in progress"), 200);
        JsonNode comments = expect(alice, "GET", task + "/comments", null, 200);
        assertThat(comments.get("content").get(0).get("content").asText()).isEqualTo("Review is in progress");
        assertThat(comments.get("content").get(0).get("authorId").asLong()).isEqualTo(bobId);
        expectError(alice, "PUT", comment, Map.of("content", "Owner edit"), 403, "FORBIDDEN");
        expectError(alice, "DELETE", comment, null, 403, "FORBIDDEN");
        expectError(bob, "PUT", base, Map.of("name", "Member edit"), 403, "FORBIDDEN");
        expectError(bob, "DELETE", base, null, 403, "FORBIDDEN");
        expectError(bob, "POST", base + "/members", Map.of("email", "carol@example.com"), 403, "FORBIDDEN");
        expectError(bob, "DELETE", base + "/members/" + aliceId, null, 403, "FORBIDDEN");
        assertProjectInaccessible(carol, base, taskId, commentId, bobId);
        assertThat(expect(carol, "GET", "/api/projects", null, 200).get("totalElements").asInt()).isZero();

        long completedId = createTask(alice, base, Map.of("title", "Completed", "assigneeId", bobId, "dueDate", "2026-06-13"));
        expect(bob, "PATCH", base + "/tasks/" + completedId + "/status", Map.of("status", "DONE"), 200);
        createTask(alice, base, Map.of("title", "Undated", "assigneeId", aliceId));
        createTask(alice, base, Map.of("title", "Due today", "dueDate", "2026-06-15"));
        long futureId = createTask(alice, base, Map.of("title", "Future", "assigneeId", bobId, "dueDate", "2026-06-16"));
        createTask(alice, base, Map.of("title", "Unassigned late", "dueDate", "2026-06-14"));
        assertSummary(alice, base, 6, 1, 2, 1, 1);
        assertSummary(bob, base, 6, 1, 2, 1, 2);
        JsonNode filtered = expect(bob, "GET", base + "/tasks?assigneeId=" + bobId
            + "&overdue=true&search=100%25&sort=dueDate,asc&size=1", null, 200);
        assertThat(filtered.get("totalElements").asInt()).isEqualTo(1);
        assertThat(filtered.get("content").get(0).get("id").asLong()).isEqualTo(taskId);

        // A second project verifies that removal/deletion cannot affect unrelated data.
        String otherBase = "/api/projects/" + expect(alice, "POST", "/api/projects", Map.of("name", "Gemini"), 201).get("id").asLong();
        addMember(alice, otherBase, "bob@example.com");
        long otherTask = createTask(alice, otherBase, Map.of("title", "Unrelated assignment", "assigneeId", bobId));
        expect(bob, "POST", otherBase + "/tasks/" + otherTask + "/comments", Map.of("content", "Keep this"), 201);
        String bobToken = bob.accessTokenValue();
        expect(alice, "DELETE", base + "/members/" + bobId, null, 204);
        assertProjectInaccessible(bob, base, taskId, commentId, bobId);
        assertThat(bob.accessTokenValue()).isEqualTo(bobToken);
        assertThat(me(bob).get("id").asLong()).isEqualTo(bobId);
        for (long assignedId : List.of(taskId, completedId, futureId)) {
            assertThat(expect(alice, "GET", base + "/tasks/" + assignedId, null, 200).path("assigneeId").isNull()).isTrue();
        }
        assertThat(expect(bob, "GET", otherBase + "/tasks/" + otherTask, null, 200).get("assigneeId").asLong()).isEqualTo(bobId);
        assertSummary(alice, base, 6, 1, 2, 1, 1);
        assertThat(expect(alice, "GET", task + "/comments", null, 200).get("content").get(0).get("id").asLong()).isEqualTo(commentId);
        assertThat(expect(bob, "GET", "/api/projects", null, 200).get("totalElements").asInt()).isEqualTo(1);

        expect(alice, "DELETE", base, null, 204);
        expectError(alice, "GET", base, null, 404, "NOT_FOUND");
        expectError(alice, "GET", task + "/comments", null, 404, "NOT_FOUND");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM projects WHERE id = ?", Long.class, projectId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM project_members WHERE project_id = ?", Long.class, projectId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tasks WHERE project_id = ?", Long.class, projectId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM comments WHERE id = ?", Long.class, commentId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Long.class)).isEqualTo(3);
        assertThat(expect(bob, "GET", otherBase + "/tasks/" + otherTask + "/comments", null, 200).get("totalElements").asInt()).isEqualTo(1);
        assertThat(me(alice).get("id").asLong()).isEqualTo(aliceId);
        assertThat(me(bob).get("id").asLong()).isEqualTo(bobId);
        assertThat(me(carol).get("id").asLong()).isEqualTo(carolId);
    }

    @Test
    void duplicateAndInvalidRequestsDoNotChangeExistingData() throws Exception {
        ApiClient alice = registerAndLogin("Alice", "alice@example.com");
        ApiClient bob = registerAndLogin("Bob", "bob@example.com");
        ApiClient carol = registerAndLogin("Carol", "carol@example.com");
        long aliceId = me(alice).get("id").asLong();
        long carolId = me(carol).get("id").asLong();
        expectError(carol, "POST", "/api/auth/register", registration("Duplicate", "ALICE@example.com"), 409, "CONFLICT");
        expectError(carol, "POST", "/api/auth/register", Map.of("displayName", "", "email", "invalid", "password", "short"), 400, "VALIDATION_FAILED");
        String base = "/api/projects/" + expect(alice, "POST", "/api/projects", Map.of("name", "Apollo"), 201).get("id").asLong();
        addMember(alice, base, "bob@example.com");
        expectError(alice, "POST", base + "/members", Map.of("email", "BOB@example.com"), 409, "CONFLICT");
        expectError(alice, "DELETE", base + "/members/" + aliceId, null, 409, "CONFLICT");
        expectError(alice, "POST", base + "/tasks", Map.of("title", "Invalid assignee", "assigneeId", carolId), 409, "CONFLICT");
        JsonNode invalid = expectError(alice, "POST", base + "/tasks", Map.of("title", " "), 400, "VALIDATION_FAILED");
        assertThat(invalid.get("fieldErrors").has("title")).isTrue();
        long taskId = createTask(alice, base, Map.of("title", "Original"));
        expectError(bob, "POST", base + "/tasks/" + taskId + "/comments", Map.of("content", " "), 400, "VALIDATION_FAILED");
        expectError(bob, "PUT", base + "/tasks/" + taskId, Map.of("title", "Changed"), 400, "VALIDATION_FAILED");
        assertThat(expect(alice, "GET", base, null, 200).get("memberCount").asInt()).isEqualTo(2);
        assertThat(expect(alice, "GET", base + "/tasks/" + taskId, null, 200).get("title").asText()).isEqualTo("Original");
        assertSummary(alice, base, 1, 0, 0, 1, 0);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Long.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM comments", Long.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{\"status\":\"UNKNOWN\"}", "[]", ""})
    void malformedJsonAndInvalidEnumsReturn400WithoutUpdatingTheTask(String json) throws Exception {
        ApiClient alice = registerAndLogin("Alice", "alice@example.com");
        String base = "/api/projects/" + expect(alice, "POST", "/api/projects", Map.of("name", "Apollo"), 201).get("id").asLong();
        long taskId = createTask(alice, base, Map.of("title", "Original"));
        JsonNode error = assertResponse(alice.sendRaw("PATCH", base + "/tasks/" + taskId + "/status", json), 400);
        assertThat(error.get("code").asText()).isEqualTo("BAD_REQUEST");
        assertThat(expect(alice, "GET", base + "/tasks/" + taskId, null, 200).get("status").asText()).isEqualTo("TODO");
    }

    @Test
    void unauthenticatedRequestsReturn401ForAllMutationMethods() throws Exception {
        ApiClient alice = registerAndLogin("Alice", "alice@example.com");
        String base = "/api/projects/" + expect(alice, "POST", "/api/projects", Map.of("name", "Apollo"), 201).get("id").asLong();
        long taskId = createTask(alice, base, Map.of("title", "Original"));
        String task = base + "/tasks/" + taskId;
        List<Operation> changes = List.of(
            new Operation("POST", base + "/tasks", Map.of("title", "Intruder")),
            new Operation("PUT", task, Map.of("title", "Changed", "priority", "LOW")),
            new Operation("PATCH", task + "/status", Map.of("status", "DONE")),
            new Operation("DELETE", task, null)
        );
        ApiClient anonymous = newClient();
        for (Operation change : changes) {
            assertThat(assertResponse(anonymous.send(change.method(), change.path(), change.body()), 401).get("code").asText())
                .isEqualTo("UNAUTHORIZED");
        }
        JsonNode original = expect(alice, "GET", task, null, 200);
        assertThat(original.get("title").asText()).isEqualTo("Original");
        assertThat(original.get("status").asText()).isEqualTo("TODO");
        assertSummary(alice, base, 1, 0, 0, 1, 0);
        expect(alice, "DELETE", task, null, 204);
    }

    @Test
    void loginSetsJwtCookiesAndLogoutClearsThemAndRevokesRefreshToken() throws Exception {
        ApiClient alice = newClient();
        expect(alice, "POST", "/api/auth/register", registration("Alice", "alice@example.com"), 201);
        expectError(alice, "GET", "/api/users/me", null, 401, "UNAUTHORIZED");
        expectError(alice, "POST", "/api/auth/login", Map.of("email", "alice@example.com", "password", "wrong-password"), 401, "INVALID_CREDENTIALS");
        expectError(alice, "GET", "/api/users/me", null, 401, "UNAUTHORIZED");

        HttpResponse<String> login = alice.send("POST", "/api/auth/login", Map.of("email", "alice@example.com", "password", "password123"));
        assertResponse(login, 200);
        assertThat(login.headers().allValues("Set-Cookie")).anySatisfy(cookie ->
            assertThat(cookie).contains("access_token=", "HttpOnly")
        );
        assertThat(login.headers().allValues("Set-Cookie")).anySatisfy(cookie ->
            assertThat(cookie).contains("refresh_token=", "HttpOnly")
        );
        String firstToken = alice.accessTokenValue();
        assertThat(firstToken).isNotBlank();

        // Independent logins remain valid until logout revokes all devices.
        expect(alice, "POST", "/api/auth/login", Map.of("email", "alice@example.com", "password", "password123"), 200);
        String secondToken = alice.accessTokenValue();
        assertThat(secondToken).isNotBlank();

        // Replay with the first token (simulate a stolen token): inject it into a fresh client.
        ApiClient replay = newClient();
        replay.useAccessToken(firstToken);
        // Logging in again does not revoke another device. Logout below revokes both.
        assertThat(me(replay).get("email").asText()).isEqualTo("alice@example.com");

        ApiClient bob = registerAndLogin("Bob", "bob@example.com");
        HttpResponse<String> logout = alice.send("POST", "/api/auth/logout", null);
        assertResponse(logout, 204);
        assertThat(logout.headers().allValues("Set-Cookie")).anySatisfy(cookie ->
            assertThat(cookie).contains("access_token=", "Max-Age=0")
        );
        assertThat(logout.headers().allValues("Set-Cookie")).anySatisfy(cookie ->
            assertThat(cookie).contains("refresh_token=", "Max-Age=0")
        );
        // After logout the CookieManager holds cleared cookies (Max-Age=0 removes them),
        // so alice can no longer call authenticated endpoints.
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = (SELECT id FROM users WHERE email = 'alice@example.com')",
            Long.class)).isZero();
        assertThat(me(bob).get("email").asText()).isEqualTo("bob@example.com");
        expectError(replay, "GET", "/api/users/me", null, 401, "UNAUTHORIZED");
    }

    private void assertProjectInaccessible(ApiClient client, String base, long taskId, long commentId, long memberId) throws Exception {
        String task = base + "/tasks/" + taskId;
        String comment = task + "/comments/" + commentId;
        for (String path : List.of(base, base + "/members", base + "/summary", base + "/tasks", task, task + "/comments")) {
            expectError(client, "GET", path, null, 404, "NOT_FOUND");
        }
        for (Operation change : List.of(
            new Operation("PUT", base, Map.of("name", "Unauthorized")),
            new Operation("DELETE", base, null),
            new Operation("POST", base + "/members", Map.of("email", "carol@example.com")),
            new Operation("DELETE", base + "/members/" + memberId, null),
            new Operation("POST", base + "/tasks", Map.of("title", "Unauthorized")),
            new Operation("PUT", task, Map.of("title", "Unauthorized", "priority", "LOW")),
            new Operation("PATCH", task + "/status", Map.of("status", "DONE")),
            new Operation("DELETE", task, null),
            new Operation("POST", task + "/comments", Map.of("content", "Unauthorized")),
            new Operation("PUT", comment, Map.of("content", "Unauthorized")),
            new Operation("DELETE", comment, null)
        )) {
            expectError(client, change.method(), change.path(), change.body(), 404, "NOT_FOUND");
        }
    }

    private void assertSummary(ApiClient client, String base, long total, long completed, long overdue, long undated, long mine) throws Exception {
        JsonNode summary = expect(client, "GET", base + "/summary", null, 200);
        assertThat(summary.get("totalTasks").asLong()).isEqualTo(total);
        assertThat(summary.get("completedTasks").asLong()).isEqualTo(completed);
        assertThat(summary.get("overdueTasks").asLong()).isEqualTo(overdue);
        assertThat(summary.get("undatedTasks").asLong()).isEqualTo(undated);
        assertThat(summary.get("myOpenTasks").asLong()).isEqualTo(mine);
    }

    private JsonNode expectError(ApiClient client, String method, String path, Object body, int status, String code) throws Exception {
        JsonNode error = expect(client, method, path, body, status);
        assertThat(error.get("code").asText()).isEqualTo(code);
        assertThat(error.get("message").asText()).isNotBlank();
        assertThat(error.get("timestamp").asText()).isNotBlank();
        return error;
    }

    private JsonNode expect(ApiClient client, String method, String path, Object body, int status) throws Exception {
        return assertResponse(client.send(method, path, body), status);
    }

    private JsonNode assertResponse(HttpResponse<String> response, int status) throws Exception {
        assertThat(response.statusCode()).as("%s %s: %s", response.request().method(), response.uri(), response.body()).isEqualTo(status);
        if (status == 204) {
            assertThat(response.body()).isEmpty();
            return objectMapper.nullNode();
        }
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/json");
        return objectMapper.readTree(response.body());
    }

    private JsonNode me(ApiClient client) throws Exception {
        return expect(client, "GET", "/api/users/me", null, 200);
    }

    private Map<String, Object> registration(String name, String email) {
        return Map.of("displayName", name, "email", email, "password", "password123");
    }

    private ApiClient registerAndLogin(String name, String email) throws Exception {
        ApiClient client = newClient();
        expect(client, "POST", "/api/auth/register", registration(name, email), 201);
        expect(client, "POST", "/api/auth/login", Map.of("email", email, "password", "password123"), 200);
        return client;
    }

    private ApiClient newClient() {
        ApiClient client = new ApiClient();
        clients.add(client);
        return client;
    }

    private void addMember(ApiClient client, String base, String email) throws Exception {
        expect(client, "POST", base + "/members", Map.of("email", email), 201);
    }

    private long createTask(ApiClient client, String base, Map<String, Object> body) throws Exception {
        return expect(client, "POST", base + "/tasks", body, 201).get("id").asLong();
    }

    private record Operation(String method, String path, Object body) {}

    private class ApiClient {
        private final URI origin = URI.create("http://localhost:" + port);
        private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(cookies)
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

        String accessTokenValue() {
            return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("access_token") && !cookie.hasExpired())
                .findFirst().orElseThrow().getValue();
        }

        void useAccessToken(String value) {
            HttpCookie cookie = new HttpCookie("access_token", value);
            cookie.setPath("/");
            cookie.setVersion(0);
            cookie.setHttpOnly(true);
            cookies.getCookieStore().add(origin, cookie);
        }

        HttpResponse<String> send(String method, String path, Object body) throws Exception {
            return sendRaw(method, path, body == null ? null : objectMapper.writeValueAsString(body));
        }

        HttpResponse<String> sendRaw(String method, String path, String json) throws Exception {
            HttpRequest.Builder request = HttpRequest.newBuilder(origin.resolve(path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
            if (json != null) {
                request.header("Content-Type", "application/json");
            }
            if (List.of("PUT", "PATCH", "DELETE").contains(method) && !path.contains("/members/")) {
                String resource = path.endsWith("/status") ? path.substring(0, path.length() - 7) : path;
                if (resource.matches(".*/(projects|tasks|comments)/[0-9]+")) {
                    long version = 0;
                    if (resource.contains("/comments/")) {
                        String collection = resource.substring(0, resource.lastIndexOf('/'));
                        long id = Long.parseLong(resource.substring(resource.lastIndexOf('/') + 1));
                        for (int page = 0; ; page++) {
                            var result = sendRaw("GET", collection + "?size=100&page=" + page, null);
                            if (result.statusCode() != 200) break;
                            var data = objectMapper.readTree(result.body());
                            boolean found = false;
                            for (var comment : data.path("content")) {
                                if (comment.path("id").asLong() == id) { version = comment.path("version").asLong(); found = true; break; }
                            }
                            if (found || page + 1 >= data.path("totalPages").asInt()) break;
                        }
                    } else {
                        var result = sendRaw("GET", resource, null);
                        if (result.statusCode() == 200) version = objectMapper.readTree(result.body()).path("version").asLong();
                    }
                    request.header("If-Match", "\"" + version + "\"");
                }
            }
            if (!method.equals("GET")) {
                var csrfResponse = sendRaw("GET", "/api/csrf", null);
                var csrf = objectMapper.readTree(csrfResponse.body());
                request.header(csrf.get("headerName").asText(), csrf.get("token").asText());
            }
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
