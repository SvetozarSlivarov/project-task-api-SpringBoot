package com.project.task.manager.ProjectTaskManager.persistence;

import com.project.task.manager.ProjectTaskManager.domain.*;
import com.project.task.manager.ProjectTaskManager.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.*;

@DataJpaTest
@ActiveProfiles("tc")
class PersistenceTest {

    @Autowired TestEntityManager em;
    @Autowired UserRepository userRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired TaskRepository taskRepository;
    @Autowired CommentRepository commentRepository;

    private User makeUser(String name, String email) {
        User u = new User();
        u.setDisplayName(name);
        u.setEmail(email);
        u.setPasswordHash("$2a$10$dummy");
        return userRepository.saveAndFlush(u);
    }

    private Project makeProject(String name, User owner) {
        Project p = new Project();
        p.setName(name);
        p.setOwner(owner);
        ProjectMember m = new ProjectMember();
        m.setProject(p);
        m.setUser(owner);
        p.getMembers().add(m);
        return projectRepository.saveAndFlush(p);
    }

    @Test
    void userEmailIsUnique() {
        makeUser("Alice", "alice@example.com");
        assertThatThrownBy(() -> makeUser("Alice2", "alice@example.com"))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void projectMembershipIsUnique() {
        User owner = makeUser("Bob", "bob@example.com");
        Project project = makeProject("P1", owner);

        ProjectMember dup = new ProjectMember();
        dup.setProject(project);
        dup.setUser(owner);
        assertThatThrownBy(() -> projectMemberRepository.saveAndFlush(dup))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void taskStatusAndPriorityStoredAsString() {
        User owner = makeUser("Carol", "carol@example.com");
        Project project = makeProject("P2", owner);

        Task task = new Task();
        task.setProject(project);
        task.setTitle("Test task");
        task.setStatus(TaskStatus.IN_PROGRESS);
        task.setPriority(TaskPriority.HIGH);
        task.setCreatedBy(owner);
        task = taskRepository.saveAndFlush(task);

        taskRepository.flush();
        Task loaded = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(loaded.getStatus()).isEqualTo(TaskStatus.IN_PROGRESS);
        assertThat(loaded.getPriority()).isEqualTo(TaskPriority.HIGH);
    }

    @Test
    void deleteTaskCascadesToComments() {
        User owner = makeUser("Dan", "dan@example.com");
        Project project = makeProject("P3", owner);

        Task task = new Task();
        task.setProject(project);
        task.setTitle("Task with comment");
        task.setCreatedBy(owner);
        task = taskRepository.saveAndFlush(task);

        Comment comment = new Comment();
        comment.setTask(task);
        comment.setAuthor(owner);
        comment.setContent("A comment");
        commentRepository.saveAndFlush(comment);

        em.clear();
        Task reloaded = taskRepository.findById(task.getId()).orElseThrow();
        taskRepository.delete(reloaded);
        taskRepository.flush();
        assertThat(commentRepository.findAll()).isEmpty();
    }

    @Test
    void deleteProjectCascadesTasksAndMembershipsButPreservesUser() {
        User owner = makeUser("Eve", "eve@example.com");
        Project project = makeProject("P4", owner);

        Task task = new Task();
        task.setProject(project);
        task.setTitle("Task");
        task.setCreatedBy(owner);
        taskRepository.saveAndFlush(task);

        em.clear();
        Project reloaded = projectRepository.findById(project.getId()).orElseThrow();
        projectRepository.delete(reloaded);
        projectRepository.flush();

        assertThat(taskRepository.findAll()).isEmpty();
        assertThat(projectMemberRepository.findAll()).isEmpty();
        assertThat(userRepository.findById(owner.getId())).isPresent();
    }

    @Test
    void taskDefaultsApplied() {
        User owner = makeUser("Frank", "frank@example.com");
        Project project = makeProject("P5", owner);

        Task task = new Task();
        task.setProject(project);
        task.setTitle("Defaults task");
        task.setCreatedBy(owner);
        task = taskRepository.saveAndFlush(task);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
        assertThat(task.getPriority()).isEqualTo(TaskPriority.MEDIUM);
        assertThat(task.getAssignee()).isNull();
        assertThat(task.getDueDate()).isNull();
        assertThat(task.getCreatedAt()).isNotNull();
    }

    @Test
    void dueDateStoredAsLocalDate() {
        User owner = makeUser("Grace", "grace@example.com");
        Project project = makeProject("P6", owner);

        LocalDate due = LocalDate.of(2026, 12, 31);
        Task task = new Task();
        task.setProject(project);
        task.setTitle("Dated task");
        task.setCreatedBy(owner);
        task.setDueDate(due);
        task = taskRepository.saveAndFlush(task);

        assertThat(taskRepository.findById(task.getId()).orElseThrow().getDueDate()).isEqualTo(due);
    }
}
