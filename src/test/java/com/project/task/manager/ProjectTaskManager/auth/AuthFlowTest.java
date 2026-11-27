package com.project.task.manager.ProjectTaskManager.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.task.manager.ProjectTaskManager.repository.RefreshTokenRepository;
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

import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@org.springframework.context.annotation.Import(com.project.task.manager.ProjectTaskManager.ApiTestClientConfig.class)
@AutoConfigureMockMvc
@ActiveProfiles("tc")
class AuthFlowTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;

    @BeforeEach
    @AfterEach
    void clean() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private String json(Map<String, Object> body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    @Test
    void registerReturns201AndDoesNotLogIn() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                    "displayName", "Alice",
                    "email", "Alice@Example.com",
                    "password", "password123"
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.email").value("alice@example.com"))
            .andExpect(jsonPath("$.displayName").value("Alice"))
            .andReturn();

        boolean hasAccessToken = Arrays.stream(result.getResponse().getCookies())
            .anyMatch(c -> "access_token".equals(c.getName()));
        assertThat(hasAccessToken).isFalse();
    }

    @Test
    void registerRejectsDuplicateEmailWith409() throws Exception {
        String body = json(Map.of(
            "displayName", "Alice",
            "email", "alice@example.com",
            "password", "password123"
        ));
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void registerRejectsInvalidInputWith400AndFieldErrors() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of(
                    "displayName", "",
                    "email", "not-an-email",
                    "password", "short"
                ))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.displayName").exists())
            .andExpect(jsonPath("$.fieldErrors.email").exists())
            .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void loginSucceedsAndCookieGrantsAccess() throws Exception {
        register("Bob", "bob@example.com", "password123");

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "bob@example.com", "password", "password123"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("bob@example.com"))
            .andReturn();

        Cookie accessToken = Arrays.stream(login.getResponse().getCookies())
            .filter(c -> "access_token".equals(c.getName()))
            .findFirst().orElseThrow();

        mockMvc.perform(get("/api/users/me").cookie(accessToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("bob@example.com"));
    }

    @Test
    void loginWithWrongPasswordReturns401() throws Exception {
        register("Bob", "bob@example.com", "password123");

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "bob@example.com", "password", "wrongpass123"))))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void protectedRouteWithoutCookieReturns401() throws Exception {
        mockMvc.perform(get("/api/users/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void logoutClearsCookiesAndRevokesRefreshToken() throws Exception {
        register("Bob", "bob@example.com", "password123");

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "bob@example.com", "password", "password123"))))
            .andExpect(status().isOk())
            .andReturn();

        Cookie accessToken = Arrays.stream(login.getResponse().getCookies())
            .filter(c -> "access_token".equals(c.getName()))
            .findFirst().orElseThrow();

        mockMvc.perform(post("/api/auth/logout").cookie(accessToken))
            .andExpect(status().isNoContent());

        assertThat(refreshTokenRepository.count()).isZero();

        mockMvc.perform(get("/api/users/me").cookie(accessToken))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void userLookupByEmailRequiresAuth() throws Exception {
        register("Bob", "bob@example.com", "password123");
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", "bob@example.com", "password", "password123"))))
            .andReturn();
        Cookie accessToken = Arrays.stream(login.getResponse().getCookies())
            .filter(c -> "access_token".equals(c.getName()))
            .findFirst().orElseThrow();

        mockMvc.perform(get("/api/users/lookup").param("email", "bob@example.com").cookie(accessToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("bob@example.com"));

        mockMvc.perform(get("/api/users/lookup").param("email", "ghost@example.com").cookie(accessToken))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    private void register(String name, String email, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("displayName", name, "email", email, "password", password))))
            .andExpect(status().isCreated());
    }
}
