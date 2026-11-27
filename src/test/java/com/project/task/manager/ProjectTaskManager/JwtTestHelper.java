package com.project.task.manager.ProjectTaskManager;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.http.MediaType;

import java.util.Arrays;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Registers a user and logs in, returning the access_token cookie for use in subsequent requests.
 */
public class JwtTestHelper {

    private final MockMvc mockMvc;
    private final ObjectMapper objectMapper;

    public JwtTestHelper(MockMvc mockMvc, ObjectMapper objectMapper) {
        this.mockMvc = mockMvc;
        this.objectMapper = objectMapper;
    }

    public Cookie registerAndLogin(String displayName, String email, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "displayName", displayName,
                    "email", email,
                    "password", password
                ))))
            .andExpect(status().isCreated());
        return login(email, password);
    }

    public Cookie login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "email", email,
                    "password", password
                ))))
            .andExpect(status().isOk())
            .andReturn();
        return extractCookie(result.getResponse(), "access_token");
    }

    public static Cookie extractCookie(MockHttpServletResponse response, String name) {
        return Arrays.stream(response.getCookies())
            .filter(c -> name.equals(c.getName()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Cookie '" + name + "' not found in response"));
    }
}
