package com.project.task.manager.ProjectTaskManager.persistence;

import com.project.task.manager.ProjectTaskManager.domain.User;
import com.project.task.manager.ProjectTaskManager.repository.ProjectRepository;
import com.project.task.manager.ProjectTaskManager.repository.UserRepository;
import com.project.task.manager.ProjectTaskManager.service.ProjectService;
import com.project.task.manager.ProjectTaskManager.service.TaskService;
import com.project.task.manager.ProjectTaskManager.service.CommentService;
import com.project.task.manager.ProjectTaskManager.web.dto.*;
import com.project.task.manager.ProjectTaskManager.web.error.ConflictException;
import com.project.task.manager.ProjectTaskManager.web.error.NotFoundException;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.List;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"
})
@ActiveProfiles("tc")
class ConcurrencyAndQueryTest {
    @Autowired ProjectService projects;
    @Autowired TaskService tasks;
    @Autowired CommentService comments;
    @Autowired UserRepository users;
    @Autowired ProjectRepository projectRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;
    @Autowired PlatformTransactionManager transactionManager;

    @BeforeEach @AfterEach void clean() {
        for (String table : List.of("comments", "tasks", "project_members", "projects", "refresh_tokens", "users")) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    User user(String name) {
        User user = new User();
        user.setEmail(name + "@example.com");
        user.setDisplayName(name);
        user.setPasswordHash("unused-in-service-tests");
        return users.save(user);
    }

    @Test void queryCountsStayBoundedAsProjectsAndMembersGrow() {
        User owner = user("owner");
        ProjectResponse first = null;
        for (int index = 0; index < 12; index++) {
            ProjectResponse project = projects.createProject(owner.getId(), new CreateProjectRequest("Project " + index, null));
            if (first == null) first = project;
        }
        for (int index = 0; index < 12; index++) {
            User member = user("member" + index);
            projects.addMember(owner.getId(), first.id(), new AddMemberRequest(member.getEmail()));
        }
        var statistics = emf.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        var page = projects.listMyProjects(owner.getId(), PageRequest.of(0, 10));
        assertThat(page.getTotalElements()).isEqualTo(12);
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);
        statistics.clear();
        assertThat(projects.listMembers(owner.getId(), first.id())).hasSize(13);
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);
        statistics.clear();
        assertThat(projects.getSummary(owner.getId(), first.id()).totalTasks()).isZero();
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);
    }

    @Test void assignmentWaitsForMembershipRemovalAndCannotRestoreRemovedAssignee() throws Exception {
        User owner = user("owner");
        User member = user("member");
        ProjectResponse project = projects.createProject(owner.getId(), new CreateProjectRequest("Project", null));
        projects.addMember(owner.getId(), project.id(), new AddMemberRequest(member.getEmail()));
        CountDownLatch removalStarted = new CountDownLatch(1);
        CountDownLatch releaseRemoval = new CountDownLatch(1);
        CountDownLatch assignmentStarted = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<?> removal = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                projects.removeMember(owner.getId(), project.id(), member.getId());
                removalStarted.countDown();
                await(releaseRemoval);
            }));
            assertThat(removalStarted.await(10, TimeUnit.SECONDS)).isTrue();
            Future<?> assignment = pool.submit(() -> {
                assignmentStarted.countDown();
                tasks.createTask(owner.getId(), project.id(), new CreateTaskRequest("Task", null, null, member.getId(), null));
            });
            assertThat(assignmentStarted.await(10, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> assignment.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            releaseRemoval.countDown();
            removal.get(10, TimeUnit.SECONDS);
            assertThatThrownBy(() -> assignment.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ConflictException.class);
        } finally {
            releaseRemoval.countDown();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tasks", Long.class)).isZero();
    }

    @Test void removedMemberCannotPostCommentAfterWaitingForProjectLock() throws Exception {
        User owner = user("owner");
        User member = user("member");
        ProjectResponse project = projects.createProject(owner.getId(), new CreateProjectRequest("Project", null));
        projects.addMember(owner.getId(), project.id(), new AddMemberRequest(member.getEmail()));
        TaskResponse task = tasks.createTask(owner.getId(), project.id(), new CreateTaskRequest("Task", null, null, null, null));
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<?> removal = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                projectRepository.findByIdForUpdate(project.id()).orElseThrow();
                projects.removeMember(owner.getId(), project.id(), member.getId());
                locked.countDown();
                await(release);
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            Future<?> post = pool.submit(() -> comments.createComment(member.getId(), project.id(), task.id(), new CreateCommentRequest("Removed member")));
            assertThatThrownBy(() -> post.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            release.countDown();
            removal.get(10, TimeUnit.SECONDS);
            assertThatThrownBy(() -> post.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(NotFoundException.class);
        } finally {
            release.countDown();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM comments", Long.class)).isZero();
    }

    @Test void historicalNamesRemainReadableAfterMembershipRemoval() {
        User owner = user("owner");
        User member = user("member");
        ProjectResponse project = projects.createProject(owner.getId(), new CreateProjectRequest("Names", null));
        projects.addMember(owner.getId(), project.id(), new AddMemberRequest(member.getEmail()));
        TaskResponse task = tasks.createTask(member.getId(), project.id(), new CreateTaskRequest("Created by member", null, null, null, null));
        comments.createComment(member.getId(), project.id(), task.id(), new CreateCommentRequest("Historical comment"));
        projects.removeMember(owner.getId(), project.id(), member.getId());

        assertThat(projects.getVisibleProject(owner.getId(), project.id()).ownerDisplayName()).isEqualTo("owner");
        assertThat(tasks.getTask(owner.getId(), project.id(), task.id()).createdByDisplayName()).isEqualTo("member");
        assertThat(comments.listComments(owner.getId(), project.id(), task.id(), PageRequest.of(0, 20)).getContent())
            .singleElement().extracting(CommentResponse::authorDisplayName).isEqualTo("member");
    }

    @Test void differentOwnersAndAuthorsDoNotIntroducePerRowQueries() {
        User viewer = user("viewer");
        for (int index = 0; index < 12; index++) {
            User owner = user("owner" + index);
            ProjectResponse project = projects.createProject(owner.getId(), new CreateProjectRequest("Project " + index, null));
            projects.addMember(owner.getId(), project.id(), new AddMemberRequest(viewer.getEmail()));
        }
        var statistics = emf.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        var projectsPage = projects.listMyProjects(viewer.getId(), PageRequest.of(0, 10));
        assertThat(projectsPage.getContent()).allSatisfy(project -> assertThat(project.ownerDisplayName()).startsWith("owner"));
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);

        ProjectResponse project = projects.createProject(viewer.getId(), new CreateProjectRequest("Authors", null));
        TaskResponse discussion = tasks.createTask(viewer.getId(), project.id(), new CreateTaskRequest("Discussion", null, null, null, null));
        for (int index = 0; index < 12; index++) {
            User author = user("author" + index);
            projects.addMember(viewer.getId(), project.id(), new AddMemberRequest(author.getEmail()));
            tasks.createTask(author.getId(), project.id(), new CreateTaskRequest("Task " + index, null, null, null, null));
            comments.createComment(author.getId(), project.id(), discussion.id(), new CreateCommentRequest("Comment " + index));
        }
        statistics.clear();
        var taskPage = tasks.listTasks(viewer.getId(), project.id(), new TaskFilterRequest(null, null, null, null, null, null, null), "createdAt,desc", PageRequest.of(0, 10));
        assertThat(taskPage.getContent()).allSatisfy(task -> assertThat(task.createdByDisplayName()).isNotBlank());
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);
        statistics.clear();
        var commentPage = comments.listComments(viewer.getId(), project.id(), discussion.id(), PageRequest.of(0, 10));
        assertThat(commentPage.getContent()).allSatisfy(comment -> assertThat(comment.authorDisplayName()).startsWith("author"));
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(5);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for test coordination");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
