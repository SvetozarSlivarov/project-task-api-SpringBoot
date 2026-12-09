package com.project.task.manager.ProjectTaskManager.service;

import com.project.task.manager.ProjectTaskManager.web.validation.VersionPrecondition;

import com.project.task.manager.ProjectTaskManager.domain.Project;
import com.project.task.manager.ProjectTaskManager.domain.Task;
import com.project.task.manager.ProjectTaskManager.domain.TaskPriority;
import com.project.task.manager.ProjectTaskManager.domain.User;
import com.project.task.manager.ProjectTaskManager.repository.ProjectMemberRepository;
import com.project.task.manager.ProjectTaskManager.repository.ProjectRepository;
import com.project.task.manager.ProjectTaskManager.repository.TaskRepository;
import com.project.task.manager.ProjectTaskManager.repository.UserRepository;
import com.project.task.manager.ProjectTaskManager.web.dto.CreateTaskRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.TaskFilterRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.TaskResponse;
import com.project.task.manager.ProjectTaskManager.web.dto.UpdateTaskRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.UpdateTaskStatusRequest;
import com.project.task.manager.ProjectTaskManager.web.error.ConflictException;
import com.project.task.manager.ProjectTaskManager.web.error.BadRequestException;
import com.project.task.manager.ProjectTaskManager.web.error.NotFoundException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;

@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public TaskService(
            TaskRepository taskRepository,
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            UserRepository userRepository,
            Clock clock
    ) {
        this.taskRepository = taskRepository;
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional
    public TaskResponse createTask(Long callerId, Long projectId, CreateTaskRequest request) {
        Project project = loadVisibleProjectForUpdate(callerId, projectId);
        User caller = loadUser(callerId);

        Task task = new Task();
        task.setProject(project);
        task.setTitle(request.title().trim());
        task.setDescription(normalizeDescription(request.description()));
        task.setPriority(request.priority() != null ? request.priority() : TaskPriority.MEDIUM);
        task.setCreatedBy(caller);
        task.setDueDate(request.dueDate());
        task.setAssignee(resolveAssignee(project, request.assigneeId()));

        return toResponse(taskRepository.saveAndFlush(task));
    }

    @Transactional(readOnly = true)
    public Page<TaskResponse> listTasks(
            Long callerId, Long projectId, TaskFilterRequest filters, String sort, Pageable pageable
    ) {
        Project project = loadVisibleProject(callerId, projectId);
        if (filters.dueDateFrom() != null && filters.dueDateTo() != null
                && filters.dueDateFrom().isAfter(filters.dueDateTo())) {
            throw new BadRequestException("dueDateFrom must be on or before dueDateTo");
        }
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        return taskRepository.findAll(TaskSpecifications.matching(project, filters, today, parseSort(sort)), pageable)
                .map(task -> TaskResponse.from(task, today));
    }

    @Transactional(readOnly = true)
    public TaskResponse getTask(Long callerId, Long projectId, Long taskId) {
        Project project = loadVisibleProject(callerId, projectId);
        return toResponse(loadTask(project, taskId));
    }

    @Transactional
    public TaskResponse updateTask(Long callerId, Long projectId, Long taskId, UpdateTaskRequest request, String ifMatch) {
        Project project = loadVisibleProjectForUpdate(callerId, projectId);
        Task task = loadTask(project, taskId);
        VersionPrecondition.requireMatch(ifMatch, task.getVersion());

        task.setTitle(request.title().trim());
        task.setDescription(normalizeDescription(request.description()));
        task.setPriority(request.priority());
        task.setDueDate(request.dueDate());
        task.setAssignee(resolveAssignee(project, request.assigneeId()));

        return toResponse(taskRepository.saveAndFlush(task));
    }

    @Transactional
    public TaskResponse updateStatus(Long callerId, Long projectId, Long taskId, UpdateTaskStatusRequest request, String ifMatch) {
        Project project = loadVisibleProjectForUpdate(callerId, projectId);
        Task task = loadTask(project, taskId);
        VersionPrecondition.requireMatch(ifMatch, task.getVersion());
        task.setStatus(request.status());
        return toResponse(taskRepository.saveAndFlush(task));
    }

    @Transactional
    public void deleteTask(Long callerId, Long projectId, Long taskId, String ifMatch) {
        Project project = loadVisibleProjectForUpdate(callerId, projectId);
        Task task = loadTask(project, taskId);
        VersionPrecondition.requireMatch(ifMatch, task.getVersion());
        taskRepository.delete(task);
    }

    /**
     * Resolves the assignee from an optional user id. Null means "unassigned".
     * The target must be a member of the project, otherwise a 409 is raised.
     */
    private User resolveAssignee(Project project, Long assigneeId) {
        if (assigneeId == null) {
            return null;
        }
        User assignee = loadUser(assigneeId);
        if (!projectMemberRepository.existsByProjectAndUser(project, assignee)) {
            throw new ConflictException("Assignee must be a member of the project");
        }
        return assignee;
    }

    private TaskResponse toResponse(Task task) {
        return TaskResponse.from(task, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
    }

    private Sort.Order parseSort(String sort) {
        String[] parts = sort.split(",", -1);
        if (parts.length > 2 || !Set.of("createdAt", "dueDate", "priority", "title").contains(parts[0])) {
            throw new BadRequestException("Sort must be createdAt, dueDate, priority, or title, optionally followed by ,asc or ,desc");
        }
        String direction = parts.length == 2 ? parts[1] : "asc";
        if (!direction.equalsIgnoreCase("asc") && !direction.equalsIgnoreCase("desc")) {
            throw new BadRequestException("Sort direction must be asc or desc");
        }
        return new Sort.Order(Sort.Direction.fromString(direction), parts[0]);
    }

    /**
     * Loads a project the caller can see. Non-members get 404 so they cannot
     * distinguish a forbidden project from a non-existent one.
     */
    private Project loadVisibleProject(Long callerId, Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
        User caller = loadUser(callerId);
        if (!projectMemberRepository.existsByProjectAndUser(project, caller)) {
            throw new NotFoundException("Project not found");
        }
        return project;
    }

    private Project loadVisibleProjectForUpdate(Long callerId, Long projectId) {
        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
        if (!projectMemberRepository.existsByProjectAndUser(project, loadUser(callerId))) {
            throw new NotFoundException("Project not found");
        }
        return project;
    }

    private Task loadTask(Project project, Long taskId) {
        return taskRepository.findByIdAndProject(taskId, project)
                .orElseThrow(() -> new NotFoundException("Task not found"));
    }

    private User loadUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
