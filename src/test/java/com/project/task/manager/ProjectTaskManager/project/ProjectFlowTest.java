package com.project.task.manager.ProjectTaskManager.project;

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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@org.springframework.context.annotation.Import(com.project.task.manager.ProjectTaskManager.ApiTestClientConfig.class)
@AutoConfigureMockMvc
@ActiveProfiles("tc")
class ProjectFlowTest {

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
    void createProjectMakesCallerOwnerAndMember() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");

        MvcResult result = mockMvc.perform(post("/api/projects").cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "Apollo", "description", "Moon mission"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Apollo"))
            .andExpect(jsonPath("$.memberCount").value(1))
            .andReturn();

        long projectId = idFrom(result);
        long aliceId = userId(alice);

        mockMvc.perform(get("/api/projects/" + projectId).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ownerId").value((int) aliceId));

        mockMvc.perform(get("/api/projects/" + projectId + "/members").cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].email").value("alice@example.com"));
    }

    @Test
    void listingReturnsOnlyCallersProjects() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");

        createProject(alice, "Apollo");
        createProject(bob, "Gemini");

        mockMvc.perform(get("/api/projects").cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].name").value("Apollo"));
    }

    @Test
    void outsiderGets404OnProject() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie carol = jwt.registerAndLogin("Carol", "carol@example.com", "password123");

        long projectId = createProject(alice, "Apollo");

        mockMvc.perform(get("/api/projects/" + projectId).cookie(carol))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void memberCannotEditOrDeleteOwnerOnlyActions() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        addMember(alice, projectId, "bob@example.com");

        mockMvc.perform(get("/api/projects/" + projectId).cookie(bob))
            .andExpect(status().isOk());

        mockMvc.perform(put("/api/projects/" + projectId).cookie(bob)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "Hijacked"))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(delete("/api/projects/" + projectId).cookie(bob))
            .andExpect(status().isForbidden());
    }

    @Test
    void duplicateMembershipReturns409() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        long projectId = createProject(alice, "Apollo");

        addMember(alice, projectId, "bob@example.com");

        mockMvc.perform(post("/api/projects/" + projectId + "/members").cookie(alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "bob@example.com"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void removingOwnerReturns409() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        long aliceId = userId(alice);

        mockMvc.perform(delete("/api/projects/" + projectId + "/members/" + aliceId).cookie(alice))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void removingMemberSucceedsAndRevokesVisibility() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        Cookie bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        long projectId = createProject(alice, "Apollo");
        addMember(alice, projectId, "bob@example.com");
        long bobId = userId(bob);

        mockMvc.perform(delete("/api/projects/" + projectId + "/members/" + bobId).cookie(alice))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/projects/" + projectId).cookie(bob))
            .andExpect(status().isNotFound());
    }

    @Test
    void deletingProjectPreservesUsers() throws Exception {
        Cookie alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        long projectId = createProject(alice, "Apollo");

        mockMvc.perform(delete("/api/projects/" + projectId).cookie(alice))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/users/me").cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("alice@example.com"));
    }

    // --- helpers ---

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

    private void addMember(Cookie ownerToken, long projectId, String email) throws Exception {
        mockMvc.perform(post("/api/projects/" + projectId + "/members").cookie(ownerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email))))
            .andExpect(status().isCreated());
    }
}
