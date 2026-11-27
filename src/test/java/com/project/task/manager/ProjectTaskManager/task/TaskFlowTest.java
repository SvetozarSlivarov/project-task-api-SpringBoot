package com.project.task.manager.ProjectTaskManager.task;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@org.springframework.context.annotation.Import(com.project.task.manager.ProjectTaskManager.ApiTestClientConfig.class)
@AutoConfigureMockMvc
@ActiveProfiles("tc")
class TaskFlowTest {

    static final Instant FIXED_NOW = Instant.parse("2026-06-15T12:00:00Z");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired TaskRepository taskRepository;
    @Autowired CommentRepository commentRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;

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
    void createTaskAppliesDefaultsAndSetsCreatedByToCaller() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long aliceId = userId(alice);
        long projectId = createProject(alice, "Apollo");

        mockMvc.perform(post(tasks(projectId)).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("title", "Write spec"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("TODO"))
            .andExpect(jsonPath("$.priority").value("MEDIUM"))
            .andExpect(jsonPath("$.assigneeId").doesNotExist())
            .andExpect(jsonPath("$.createdById").value((int) aliceId))
            .andExpect(jsonPath("$.overdue").value(false));
    }

    @Test
    void assignToMemberSucceedsAndNonMemberIsRejectedWith409() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        Cookie carol = jwt.registerAndLogin("Carol", "carol@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        addMember(alice, projectId, "bob@example.com");
        long bobId = userId(bob);
        long carolId = userId(carol);

        Map<String, Object> toBob = new HashMap<>();
        toBob.put("title", "Task for Bob");
        toBob.put("assigneeId", bobId);
        mockMvc.perform(post(tasks(projectId)).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON).content(json(toBob)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.assigneeId").value((int) bobId));

        Map<String, Object> toCarol = new HashMap<>();
        toCarol.put("title", "Task for Carol");
        toCarol.put("assigneeId", carolId);
        mockMvc.perform(post(tasks(projectId)).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON).content(json(toCarol)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void updateCanUnassignWithNullAssignee() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        addMember(alice, projectId, "bob@example.com");
        long bobId = userId(bob);

        Map<String, Object> create = new HashMap<>();
        create.put("title", "Assigned task");
        create.put("assigneeId", bobId);
        long taskId = idFrom(mockMvc.perform(post(tasks(projectId)).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON).content(json(create)))
            .andExpect(status().isCreated()).andReturn());

        Map<String, Object> update = new HashMap<>();
        update.put("title", "Assigned task");
        update.put("priority", "HIGH");
        update.put("assigneeId", null);
        mockMvc.perform(put(tasks(projectId) + "/" + taskId).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON).content(json(update)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.assigneeId").doesNotExist())
            .andExpect(jsonPath("$.priority").value("HIGH"));
    }

    @Test
    void patchStatusUpdatesOnlyStatus() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        long taskId = createTask(alice, projectId, "Task");

        mockMvc.perform(patch(tasks(projectId) + "/" + taskId + "/status").cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "IN_PROGRESS"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void overdueFlagReflectsPastDueDateAndStatus() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice, "Apollo");

        long overdueTask = idFrom(mockMvc.perform(post(tasks(projectId)).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("title", "Late", "dueDate", "2026-06-01"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.overdue").value(true))
            .andReturn());

        mockMvc.perform(patch(tasks(projectId) + "/" + overdueTask + "/status").cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "DONE"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.overdue").value(false));

        mockMvc.perform(post(tasks(projectId)).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("title", "Future", "dueDate", "2026-12-31"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.overdue").value(false));
    }

    @Test
    void outsiderCannotAccessTasks() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie carol = jwt.registerAndLogin("Carol", "carol@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        long taskId = createTask(alice, projectId, "Secret");

        mockMvc.perform(get(tasks(projectId)).cookie(carol))
            .andExpect(status().isNotFound());
        mockMvc.perform(get(tasks(projectId) + "/" + taskId).cookie(carol))
            .andExpect(status().isNotFound());
        mockMvc.perform(post(tasks(projectId)).cookie(carol)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("title", "Intrude"))))
            .andExpect(status().isNotFound());
    }

    @Test
    void anyMemberCanManageTasks() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        addMember(alice, projectId, "bob@example.com");
        long taskId = createTask(alice, projectId, "Shared task");

        Map<String, Object> update = new HashMap<>();
        update.put("title", "Edited by Bob");
        update.put("priority", "LOW");
        update.put("assigneeId", null);
        mockMvc.perform(put(tasks(projectId) + "/" + taskId).cookie(bob)
                .contentType(MediaType.APPLICATION_JSON).content(json(update)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Edited by Bob"));

        mockMvc.perform(delete(tasks(projectId) + "/" + taskId).cookie(bob))
            .andExpect(status().isNoContent());
    }

    @Test
    void invalidTaskInputReturns400() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice, "Apollo");

        mockMvc.perform(post(tasks(projectId)).cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("title", ""))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.title").exists());
    }

    @Test
    void listingIsOrderedNewestFirst() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        createTask(alice, projectId, "First");
        createTask(alice, projectId, "Second");
        createTask(alice, projectId, "Third");

        mockMvc.perform(get(tasks(projectId)).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.content[0].title").value("Third"))
            .andExpect(jsonPath("$.content[2].title").value("First"));
    }

    // --- helpers ---

    private String tasks(long projectId) {
        return "/api/projects/" + projectId + "/tasks";
    }

    private String json(Map<String, Object> body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private long idFrom(MvcResult result) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.get("id").asLong();
    }

    private long userId(Cookie token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/users/me").cookie(token))
            .andExpect(status().isOk())
            .andReturn();
        return idFrom(result);
    }

    private long createProject(Cookie token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects").cookie(token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name))))
            .andExpect(status().isCreated())
            .andReturn();
        return idFrom(result);
    }

    private long createTask(Cookie token, long projectId, String title) throws Exception {
        return idFrom(mockMvc.perform(post(tasks(projectId)).cookie(token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("title", title))))
            .andExpect(status().isCreated()).andReturn());
    }

    private void addMember(Cookie ownerToken, long projectId, String email) throws Exception {
        mockMvc.perform(post("/api/projects/" + projectId + "/members").cookie(ownerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email))))
            .andExpect(status().isCreated());
    }
}
