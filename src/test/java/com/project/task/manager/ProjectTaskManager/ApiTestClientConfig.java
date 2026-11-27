package com.project.task.manager.ProjectTaskManager;

import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.regex.Pattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

/** Existing business-flow tests use current versions and valid CSRF. Security regression tests opt out. */
@TestConfiguration
public class ApiTestClientConfig {
    @Bean MockMvcBuilderCustomizer apiClientDefaults(JdbcTemplate jdbc) {
        return builder -> builder.defaultRequest(get("/").with(csrf()).with(request -> {
            if (java.util.Set.of("PUT", "PATCH", "DELETE").contains(request.getMethod()) && request.getHeader("If-Match") == null) {
                var match = Pattern.compile("/(projects|tasks|comments)/(\\d+)(?:/status)?$").matcher(request.getRequestURI());
                if (match.find()) {
                    var versions = jdbc.queryForList("SELECT version FROM " + match.group(1) + " WHERE id = ?", Long.class, Long.parseLong(match.group(2)));
                    request.addHeader("If-Match", "\"" + (versions.isEmpty() ? 0 : versions.get(0)) + "\"");
                }
            }
            return request;
        }));
    }
}
