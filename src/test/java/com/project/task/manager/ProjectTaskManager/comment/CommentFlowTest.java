package com.project.task.manager.ProjectTaskManager.comment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.task.manager.ProjectTaskManager.JwtTestHelper;
import com.project.task.manager.ProjectTaskManager.repository.CommentRepository;
import com.project.task.manager.ProjectTaskManager.repository.ProjectMemberRepository;
import com.project.task.manager.ProjectTaskManager.repository.ProjectRepository;
import com.project.task.manager.ProjectTaskManager.repository.RefreshTokenRepository;
import com.project.task.manager.ProjectTaskManager.repository.TaskRepository;
import com.project.task.manager.ProjectTaskManager.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@org.springframework.context.annotation.Import(com.project.task.manager.ProjectTaskManager.ApiTestClientConfig.class)
@AutoConfigureMockMvc
@ActiveProfiles("tc")
class CommentFlowTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired TaskRepository taskRepository;
    @Autowired CommentRepository commentRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private JwtTestHelper jwt;

    @BeforeEach
    void setUp() {
        jwt = new JwtTestHelper(mockMvc, objectMapper);
    }

    @BeforeEach
    @AfterEach
    void clean() {
        commentRepository.deleteAll();
        taskRepository.deleteAll();
        projectMemberRepository.deleteAll();
        projectRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void memberCanCreateReadUpdateAndDeleteOwnComment() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        long aliceId = userId(alice);
        long bobId = userId(bob);
        long projectId = createProject(alice);
        addMember(alice, projectId, "bob@example.com");
        long taskId = createTask(alice, projectId);
        String url = comments(projectId, taskId);

        JsonNode created = body(mockMvc.perform(post(url).cookie(bob)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "  Progress update  ", "authorId", aliceId))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.taskId").value((int) taskId))
            .andExpect(jsonPath("$.authorId").value((int) bobId))
            .andExpect(jsonPath("$.content").value("Progress update"))
            .andExpect(jsonPath("$.createdAt").isNotEmpty())
            .andExpect(jsonPath("$.updatedAt").isNotEmpty())
            .andExpect(jsonPath("$.author").doesNotExist())
            .andReturn());
        long commentId = created.get("id").asLong();
        mockMvc.perform(get(url).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].content").value("Progress update"));

        JsonNode updated = body(mockMvc.perform(put(url + "/" + commentId).cookie(bob)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "  Finished  ", "authorId", aliceId))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content").value("Finished"))
            .andExpect(jsonPath("$.authorId").value((int) bobId))
            .andReturn());
        Instant createdAt = Instant.parse(created.get("createdAt").asText()).truncatedTo(ChronoUnit.MICROS);
        Instant updatedAt = Instant.parse(updated.get("updatedAt").asText());
        assertThat(Instant.parse(updated.get("createdAt").asText())).isEqualTo(createdAt);
        assertThat(updatedAt).isAfter(createdAt);
        var persisted = commentRepository.findById(commentId).orElseThrow();
        assertThat(persisted.getContent()).isEqualTo("Finished");
        assertThat(persisted.getUpdatedAt()).isEqualTo(updatedAt.truncatedTo(ChronoUnit.MICROS));

        mockMvc.perform(delete(url + "/" + commentId).cookie(bob))
            .andExpect(status().isNoContent());
        mockMvc.perform(get(url).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));
        assertThat(commentRepository.existsById(commentId)).isFalse();
    }

    @Test
    void otherMembersIncludingProjectOwnerCanReadButCannotChangeComment() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        Cookie carol = jwt.registerAndLogin("Carol", "carol@example.com", "password123");
        long projectId = createProject(alice);
        addMember(alice, projectId, "bob@example.com");
        addMember(alice, projectId, "carol@example.com");
        String url = comments(projectId, createTask(alice, projectId));
        long commentId = createComment(bob, url, "Bob's comment");

        for (Cookie reader : List.of(alice, carol)) {
            mockMvc.perform(get(url).cookie(reader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].content").value("Bob's comment"));
            mockMvc.perform(put(url + "/" + commentId).cookie(reader)
                    .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("content", "Edited"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mockMvc.perform(delete(url + "/" + commentId).cookie(reader))
                .andExpect(status().isForbidden());
        }
        assertThat(commentRepository.findById(commentId).orElseThrow().getContent()).isEqualTo("Bob's comment");
    }

    @Test
    void outsiderCannotReadPostEditOrDeleteComments() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie carol = jwt.registerAndLogin("Carol", "carol@example.com", "password123");
        long projectId = createProject(alice);
        String url = comments(projectId, createTask(alice, projectId));
        long commentId = createComment(alice, url, "Private");
        assertAllOperationsNotFound(carol, url, commentId);
        assertThat(commentRepository.findById(commentId).orElseThrow().getContent()).isEqualTo("Private");
    }

    @Test
    void removingAuthorRevokesCommentAccessInExistingSession() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        long projectId = createProject(alice);
        addMember(alice, projectId, "bob@example.com");
        String url = comments(projectId, createTask(alice, projectId));
        long commentId = createComment(bob, url, "Retained after removal");

        mockMvc.perform(delete("/api/projects/" + projectId + "/members/" + userId(bob)).cookie(alice))
            .andExpect(status().isNoContent());
        assertAllOperationsNotFound(bob, url, commentId);
        mockMvc.perform(get(url).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].content").value("Retained after removal"));
    }

    @Test
    void taskMustBelongToProjectForEveryOperation() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        long otherProjectId = createProject(alice);
        long taskId = createTask(alice, projectId);
        long commentId = createComment(alice, comments(projectId, taskId), "Original");

        assertAllOperationsNotFound(alice, comments(otherProjectId, taskId), commentId);
        assertThat(commentRepository.findById(commentId).orElseThrow().getContent()).isEqualTo("Original");
    }

    @Test
    void commentMustBelongToTaskEvenWhenCallerIsItsAuthor() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        long otherProjectId = createProject(alice);
        String url = comments(projectId, createTask(alice, projectId));
        long commentId = createComment(alice, url, "Original");

        for (String wrongUrl : List.of(
            comments(projectId, createTask(alice, projectId)),
            comments(otherProjectId, createTask(alice, otherProjectId))
        )) {
            mockMvc.perform(get(wrongUrl).cookie(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
            assertMutationsNotFound(alice, wrongUrl, commentId);
        }
        assertThat(commentRepository.findById(commentId).orElseThrow().getContent()).isEqualTo("Original");
    }

    @Test
    void missingParentsAndCommentsReturn404() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        long taskId = createTask(alice, projectId);
        assertAllOperationsNotFound(alice, comments(Long.MAX_VALUE, taskId), Long.MAX_VALUE);
        assertAllOperationsNotFound(alice, comments(projectId, Long.MAX_VALUE), Long.MAX_VALUE);
        assertMutationsNotFound(alice, comments(projectId, taskId), Long.MAX_VALUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"content\":null}", "{\"content\":\"\"}", "{\"content\":\"   \"}"})
    void missingOrBlankContentIsRejectedOnCreateAndUpdate(String request) throws Exception {
        assertInvalidContent(request);
    }

    @Test
    void oversizedContentIsRejectedOnCreateAndUpdate() throws Exception {
        assertInvalidContent(json(Map.of("content", "x".repeat(10001))));
    }

    @Test
    void listingUsesCreationTimeThenIdAscendingAcrossPages() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        String url = comments(projectId, createTask(alice, projectId));
        long newestId = createComment(alice, url, "Newest");
        long firstId = createComment(alice, url, "First tied comment");
        long secondId = createComment(alice, url, "Second tied comment");
        Timestamp early = Timestamp.from(Instant.parse("2026-01-01T12:00:00Z"));
        Timestamp late = Timestamp.from(Instant.parse("2026-01-02T12:00:00Z"));
        jdbcTemplate.update("UPDATE comments SET created_at = ? WHERE id IN (?, ?)", early, firstId, secondId);
        jdbcTemplate.update("UPDATE comments SET created_at = ? WHERE id = ?", late, newestId);
        createComment(alice, comments(projectId, createTask(alice, projectId)), "Other task");

        mockMvc.perform(get(url).cookie(alice).param("page", "0").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(2))
            .andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.content.length()").value(2))
            .andExpect(jsonPath("$.content[0].id").value((int) firstId))
            .andExpect(jsonPath("$.content[1].id").value((int) secondId));
        mockMvc.perform(get(url).cookie(alice).param("page", "1").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content.length()").value(1))
            .andExpect(jsonPath("$.content[0].id").value((int) newestId));
        mockMvc.perform(get(url).cookie(alice).param("page", "2").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content").isEmpty())
            .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void pageSizeAndPageNumberAreBounded() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        String url = comments(projectId, createTask(alice, projectId));
        mockMvc.perform(get(url).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(20));
        mockMvc.perform(get(url).cookie(alice).param("page", "-1").param("size", "0"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(1));
        mockMvc.perform(get(url).cookie(alice).param("size", "101"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        String url = comments(projectId, createTask(alice, projectId));
        long commentId = createComment(alice, url, "Original");
        String content = json(Map.of("content", "Edited"));

        mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(content))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(put(url + "/" + commentId).contentType(MediaType.APPLICATION_JSON).content(content))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(url + "/" + commentId))
            .andExpect(status().isUnauthorized());
        assertThat(commentRepository.findById(commentId).orElseThrow().getContent()).isEqualTo("Original");
    }

    @Test
    void deletingTaskRemovesCommentsAndPreservesUsers() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        long taskId = createTask(alice, projectId);
        long commentId = createComment(alice, comments(projectId, taskId), "Child comment");

        mockMvc.perform(delete("/api/projects/" + projectId + "/tasks/" + taskId).cookie(alice))
            .andExpect(status().isNoContent());
        assertThat(commentRepository.existsById(commentId)).isFalse();
        assertThat(userRepository.count()).isEqualTo(1);
    }

    private void assertInvalidContent(String request) throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice);
        String url = comments(projectId, createTask(alice, projectId));
        long commentId = createComment(alice, url, "Original");
        for (var operation : List.of(post(url), put(url + "/" + commentId))) {
            mockMvc.perform(operation.cookie(alice)
                    .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.content").exists());
        }
        assertThat(commentRepository.count()).isEqualTo(1);
        assertThat(commentRepository.findById(commentId).orElseThrow().getContent()).isEqualTo("Original");
    }

    private void assertAllOperationsNotFound(Cookie token, String url, long commentId) throws Exception {
        mockMvc.perform(get(url).cookie(token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post(url).cookie(token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("content", "Intrude"))))
            .andExpect(status().isNotFound());
        assertMutationsNotFound(token, url, commentId);
    }

    private void assertMutationsNotFound(Cookie token, String url, long commentId) throws Exception {
        mockMvc.perform(put(url + "/" + commentId).cookie(token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("content", "Intrude"))))
            .andExpect(status().isNotFound());
        mockMvc.perform(delete(url + "/" + commentId).cookie(token))
            .andExpect(status().isNotFound());
    }

    private String comments(long projectId, long taskId) {
        return "/api/projects/" + projectId + "/tasks/" + taskId + "/comments";
    }

    private String json(Map<String, Object> content) throws Exception {
        return objectMapper.writeValueAsString(content);
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private long idFrom(MvcResult result) throws Exception {
        return body(result).get("id").asLong();
    }

    private long userId(Cookie token) throws Exception {
        return idFrom(mockMvc.perform(get("/api/users/me").cookie(token))
            .andExpect(status().isOk()).andReturn());
    }

    private long createProject(Cookie token) throws Exception {
        return idFrom(mockMvc.perform(post("/api/projects").cookie(token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "Apollo"))))
            .andExpect(status().isCreated()).andReturn());
    }

    private long createTask(Cookie token, long projectId) throws Exception {
        return idFrom(mockMvc.perform(post("/api/projects/" + projectId + "/tasks").cookie(token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("title", "Shared task"))))
            .andExpect(status().isCreated()).andReturn());
    }

    private long createComment(Cookie token, String url, String content) throws Exception {
        return idFrom(mockMvc.perform(post(url).cookie(token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("content", content))))
            .andExpect(status().isCreated()).andReturn());
    }

    private void addMember(Cookie token, long projectId, String email) throws Exception {
        mockMvc.perform(post("/api/projects/" + projectId + "/members").cookie(token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("email", email))))
            .andExpect(status().isCreated());
    }
}
