package com.project.task.manager.ProjectTaskManager.task;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.task.manager.ProjectTaskManager.JwtTestHelper;
import com.project.task.manager.ProjectTaskManager.domain.Task;
import com.project.task.manager.ProjectTaskManager.domain.TaskPriority;
import com.project.task.manager.ProjectTaskManager.domain.TaskStatus;
import com.project.task.manager.ProjectTaskManager.repository.*;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@org.springframework.context.annotation.Import(com.project.task.manager.ProjectTaskManager.ApiTestClientConfig.class)
@AutoConfigureMockMvc
@ActiveProfiles("tc")
class TaskQueryFlowTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(Instant.parse("2026-06-15T23:30:00Z"), ZoneId.of("Europe/Sofia"));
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
    @Autowired JdbcTemplate jdbcTemplate;

    private JwtTestHelper jwt;
    private Cookie alice;
    private Cookie bob;
    private long aliceId;
    private long bobId;
    private long projectId;

    @BeforeEach
    void setUp() throws Exception {
        clean();
        jwt = new JwtTestHelper(mockMvc, objectMapper);
        alice = jwt.registerAndLogin("Alice", "alice@example.com", "password123");
        bob = jwt.registerAndLogin("Bob", "bob@example.com", "password123");
        aliceId = userId(alice);
        bobId = userId(bob);
        projectId = createProject();
        mockMvc.perform(post("/api/projects/" + projectId + "/members").cookie(alice)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("email", "bob@example.com"))))
            .andExpect(status().isCreated());
    }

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
    void allFiltersCombineAndStayWithinTheRequestedProject() throws Exception {
        long match = seed(projectId, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.HIGH, bobId, TODAY.minusDays(1));
        seed(projectId, "Release", "API guide", TaskStatus.TODO, TaskPriority.HIGH, bobId, TODAY.minusDays(1));
        seed(projectId, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.LOW, bobId, TODAY.minusDays(1));
        seed(projectId, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.HIGH, aliceId, TODAY.minusDays(1));
        seed(projectId, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.HIGH, null, TODAY.minusDays(1));
        seed(projectId, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.HIGH, bobId, TODAY.minusDays(3));
        seed(projectId, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.HIGH, bobId, TODAY.plusDays(1));
        seed(projectId, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.HIGH, bobId, null);
        seed(projectId, "Unrelated", null, TaskStatus.IN_PROGRESS, TaskPriority.HIGH, bobId, TODAY.minusDays(1));
        long otherProject = createProject();
        seed(otherProject, "Release", "API guide", TaskStatus.IN_PROGRESS, TaskPriority.HIGH, aliceId, TODAY.minusDays(1));

        JsonNode result = list(Map.of(
            "status", "IN_PROGRESS", "priority", "HIGH", "assigneeId", Long.toString(bobId),
            "dueDateFrom", "2026-06-13", "dueDateTo", "2026-06-16", "overdue", "true", "search", " api "
        ));
        assertThat(ids(result)).containsExactly(match);
        assertThat(result.get("totalElements").asLong()).isEqualTo(1);
        assertThat(ids(list(Map.of("search", "release")))).hasSize(8);
        assertThat(ids(list(Map.of("assigneeId", Long.toString(Long.MAX_VALUE))))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "dueDateFrom,2026-06-15,2",
        "dueDateTo,2026-06-15,2"
    })
    void oneSidedDateFiltersIncludeTheirBoundary(String parameter, String date, int expectedCount) throws Exception {
        seed("Before", TODAY.minusDays(1));
        long boundary = seed("Boundary", TODAY);
        seed("After", TODAY.plusDays(1));
        seed("Undated", null);
        List<Long> result = ids(list(Map.of(parameter, date)));
        assertThat(result).hasSize(expectedCount).contains(boundary);
    }

    @Test
    void equalDateBoundsMatchOnlyThatDateAndReversedBoundsAreRejected() throws Exception {
        seed("Before", TODAY.minusDays(1));
        long match = seed("Same day", TODAY);
        seed("After", TODAY.plusDays(1));
        seed("Undated", null);
        assertThat(ids(list(Map.of("dueDateFrom", "2026-06-15", "dueDateTo", "2026-06-15"))))
            .containsExactly(match);
        mockMvc.perform(get(tasks()).cookie(alice).param("dueDateFrom", "2026-06-16").param("dueDateTo", "2026-06-15"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void overdueFalseIncludesDoneUndatedTodayAndFutureTasks() throws Exception {
        long overdue = seed("Late", TODAY.minusDays(1));
        long today = seed("Today", TODAY);
        long future = seed("Future", TODAY.plusDays(1));
        long undated = seed("Undated", null);
        long done = seed(projectId, "Done", null, TaskStatus.DONE, TaskPriority.HIGH, aliceId, TODAY.minusDays(1));
        assertThat(ids(list(Map.of("overdue", "true")))).containsExactly(overdue);
        JsonNode notOverdue = list(Map.of("overdue", "false"));
        assertThat(ids(notOverdue)).containsExactlyInAnyOrder(today, future, undated, done);
        for (JsonNode task : notOverdue.get("content")) {
            assertThat(task.get("overdue").asBoolean()).isFalse();
        }
        assertThat(ids(list(Map.of("status", "DONE", "overdue", "true")))).isEmpty();
        mockMvc.perform(get(tasks() + "/" + today).cookie(alice))
            .andExpect(status().isOk()).andExpect(jsonPath("$.overdue").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"%", "_", "!", "\\", "!_%\\"})
    void searchTreatsWildcardsAndEscapeCharactersLiterally(String search) throws Exception {
        long title = seed(projectId, "Before " + search + " after", null, TaskStatus.TODO, TaskPriority.MEDIUM, null, null);
        long description = seed(projectId, "Other task", "Before " + search + " after", TaskStatus.TODO, TaskPriority.MEDIUM, null, null);
        seed("Before abc after", null);
        seed("Unrelated", null);
        assertThat(ids(list(Map.of("search", search)))).containsExactlyInAnyOrder(title, description);
    }

    @Test
    void searchIsCaseInsensitiveAcrossTitleAndDescriptionAndBlankSearchIsIgnored() throws Exception {
        long title = seed("RELEASE checklist", null);
        long description = seed(projectId, "Documentation", "Prepare the release notes", TaskStatus.TODO, TaskPriority.MEDIUM, null, null);
        seed("Other", null);
        assertThat(ids(list(Map.of("search", "ReLeAsE")))).containsExactlyInAnyOrder(title, description);
        assertThat(ids(list(Map.of("search", "   ")))).hasSize(3);
    }

    @ParameterizedTest
    @CsvSource(value = {
        "createdAt,asc|5 4 1 2 3",
        "createdAt,desc|3 2 1 4 5",
        "dueDate,asc|3 1 5 2 4",
        "dueDate,desc|5 1 3 4 2",
        "priority,asc|3 2 4 1 5",
        "priority,desc|5 1 4 2 3",
        "title,asc|2 3 1 4 5",
        "title,desc|5 4 1 3 2",
        "title|2 3 1 4 5",
        "DEFAULT|3 2 1 4 5"
    }, delimiter = '|')
    void sortingIsStableAcrossPagesWithSemanticPriorityAndNullDatesLast(String sort, String expectedOrder) throws Exception {
        List<Long> tasks = List.of(
            seed(projectId, "bravo", null, TaskStatus.TODO, TaskPriority.HIGH, null, TODAY),
            seed(projectId, "Alpha", null, TaskStatus.TODO, TaskPriority.MEDIUM, null, null),
            seed(projectId, "alpha", null, TaskStatus.TODO, TaskPriority.LOW, null, TODAY.minusDays(1)),
            seed(projectId, "charlie", null, TaskStatus.TODO, TaskPriority.MEDIUM, null, null),
            seed(projectId, "Delta", null, TaskStatus.TODO, TaskPriority.HIGH, null, TODAY)
        );
        int[] creationDays = {13, 14, 14, 12, 11};
        for (int i = 0; i < tasks.size(); i++) {
            jdbcTemplate.update("UPDATE tasks SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.parse("2026-06-" + creationDays[i] + "T12:00:00Z")), tasks.get(i));
        }
        List<Long> actual = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            var request = get(tasks()).cookie(alice).param("size", "2").param("page", Integer.toString(page));
            if (!sort.equals("DEFAULT")) {
                request.param("sort", sort);
            }
            JsonNode result = body(mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(page))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3)).andReturn());
            actual.addAll(ids(result));
        }
        List<Long> expected = new ArrayList<>();
        for (String index : expectedOrder.split(" ")) {
            expected.add(tasks.get(Integer.parseInt(index) - 1));
        }
        assertThat(actual).containsExactlyElementsOf(expected);
        assertThat(ids(list(Map.of("page", "3", "size", "2")))).isEmpty();
    }

    @Test
    void filtersAndSortApplyBeforePaginationAndCountOnlyMatchingTasks() throws Exception {
        long first = seed(projectId, "Alpha", null, TaskStatus.IN_REVIEW, TaskPriority.LOW, null, null);
        seed(projectId, "Aardvark", null, TaskStatus.DONE, TaskPriority.LOW, null, null);
        long second = seed(projectId, "Bravo", null, TaskStatus.IN_REVIEW, TaskPriority.LOW, null, null);
        JsonNode page = list(Map.of("status", "IN_REVIEW", "sort", "title,asc", "size", "1", "page", "1"));
        assertThat(ids(page)).containsExactly(second).doesNotContain(first);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(value = {
        "status|UNKNOWN", "priority|URGENT", "assigneeId|-1", "assigneeId|0", "assigneeId|abc",
        "dueDateFrom|not-a-date", "dueDateTo|2026-02-30", "overdue|sometimes",
        "page|abc", "size|abc", "sort|unknown,asc", "sort|title,sideways",
        "sort|title,", "sort|title,asc,id", "sort|assignee.email,asc"
    }, delimiter = '|')
    void invalidQueryParametersReturnJson400(String parameter, String value) throws Exception {
        mockMvc.perform(get(tasks()).cookie(alice).param(parameter, value))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").isNotEmpty())
            .andExpect(jsonPath("$.message").isNotEmpty())
            .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void emptyProjectSummaryHasZeroCounts() throws Exception {
        mockMvc.perform(get(summary()).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.projectId").value((int) projectId))
            .andExpect(jsonPath("$.totalTasks").value(0))
            .andExpect(jsonPath("$.completedTasks").value(0))
            .andExpect(jsonPath("$.overdueTasks").value(0))
            .andExpect(jsonPath("$.undatedTasks").value(0))
            .andExpect(jsonPath("$.myOpenTasks").value(0));
    }

    @Test
    void summaryCountsUseUtcAndCurrentCallerAndReflectTaskChanges() throws Exception {
        long overdue = seed(projectId, "Late", null, TaskStatus.TODO, TaskPriority.HIGH, aliceId, TODAY.minusDays(1));
        seed(projectId, "Today", null, TaskStatus.IN_PROGRESS, TaskPriority.LOW, aliceId, TODAY);
        seed(projectId, "Future", null, TaskStatus.IN_REVIEW, TaskPriority.MEDIUM, bobId, TODAY.plusDays(1));
        seed(projectId, "Undated open", null, TaskStatus.TODO, TaskPriority.MEDIUM, null, null);
        seed(projectId, "Done late", null, TaskStatus.DONE, TaskPriority.HIGH, aliceId, TODAY.minusDays(1));
        seed(projectId, "Done undated", null, TaskStatus.DONE, TaskPriority.LOW, bobId, null);
        seed(createProject(), "Other project", null, TaskStatus.TODO, TaskPriority.HIGH, aliceId, TODAY.minusDays(1));

        for (Cookie session : List.of(alice, bob)) {
            mockMvc.perform(get(summary()).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(6))
                .andExpect(jsonPath("$.completedTasks").value(2))
                .andExpect(jsonPath("$.overdueTasks").value(1))
                .andExpect(jsonPath("$.undatedTasks").value(2))
                .andExpect(jsonPath("$.myOpenTasks").value(session == alice ? 2 : 1));
        }
        mockMvc.perform(patch(tasks() + "/" + overdue + "/status").cookie(alice)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", "DONE"))))
            .andExpect(status().isOk());
        mockMvc.perform(get(summary()).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.completedTasks").value(3))
            .andExpect(jsonPath("$.overdueTasks").value(0))
            .andExpect(jsonPath("$.myOpenTasks").value(1));
        mockMvc.perform(delete(tasks() + "/" + overdue).cookie(alice))
            .andExpect(status().isNoContent());
        mockMvc.perform(get(summary()).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalTasks").value(5))
            .andExpect(jsonPath("$.completedTasks").value(2));
    }

    @Test
    void queriesRequireCurrentMembershipAndRemovalUnassignsTasks() throws Exception {
        Cookie carol = jwt.registerAndLogin("Carol", "carol@example.com", "password123");
        seed(projectId, "Bob's task", null, TaskStatus.TODO, TaskPriority.HIGH, bobId, TODAY.minusDays(1));
        for (String url : List.of(tasks() + "?overdue=true&sort=priority,desc", summary())) {
            mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(url).cookie(carol)).andExpect(status().isNotFound());
            mockMvc.perform(get(url).cookie(bob)).andExpect(status().isOk());
        }
        mockMvc.perform(delete("/api/projects/" + projectId + "/members/" + bobId).cookie(alice))
            .andExpect(status().isNoContent());
        for (String url : List.of(tasks() + "?overdue=true", summary())) {
            mockMvc.perform(get(url).cookie(bob)).andExpect(status().isNotFound());
        }
        assertThat(ids(list(Map.of("assigneeId", Long.toString(bobId))))).isEmpty();
        mockMvc.perform(get(summary()).cookie(alice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalTasks").value(1))
            .andExpect(jsonPath("$.overdueTasks").value(1))
            .andExpect(jsonPath("$.myOpenTasks").value(0));
        mockMvc.perform(get("/api/projects/" + Long.MAX_VALUE + "/summary").cookie(alice))
            .andExpect(status().isNotFound());
    }

    private long seed(String title, LocalDate dueDate) {
        return seed(projectId, title, null, TaskStatus.TODO, TaskPriority.MEDIUM, null, dueDate);
    }

    private long seed(long targetProject, String title, String description, TaskStatus status, TaskPriority priority,
                      Long assigneeId, LocalDate dueDate) {
        Task task = new Task();
        task.setProject(projectRepository.findById(targetProject).orElseThrow());
        task.setCreatedBy(userRepository.findById(aliceId).orElseThrow());
        task.setTitle(title);
        task.setDescription(description);
        task.setStatus(status);
        task.setPriority(priority);
        task.setAssignee(assigneeId == null ? null : userRepository.findById(assigneeId).orElseThrow());
        task.setDueDate(dueDate);
        return taskRepository.save(task).getId();
    }

    private JsonNode list(Map<String, String> parameters) throws Exception {
        var request = get(tasks()).cookie(alice);
        parameters.forEach(request::param);
        return body(mockMvc.perform(request).andExpect(status().isOk()).andReturn());
    }

    private List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(task -> ids.add(task.get("id").asLong()));
        return ids;
    }

    private String tasks() {
        return "/api/projects/" + projectId + "/tasks";
    }

    private String summary() {
        return "/api/projects/" + projectId + "/summary";
    }

    private String json(Map<String, Object> content) throws Exception {
        return objectMapper.writeValueAsString(content);
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private long userId(Cookie token) throws Exception {
        return body(mockMvc.perform(get("/api/users/me").cookie(token))
            .andExpect(status().isOk()).andReturn()).get("id").asLong();
    }

    private long createProject() throws Exception {
        return body(mockMvc.perform(post("/api/projects").cookie(alice)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "Apollo"))))
            .andExpect(status().isCreated()).andReturn()).get("id").asLong();
    }
}
