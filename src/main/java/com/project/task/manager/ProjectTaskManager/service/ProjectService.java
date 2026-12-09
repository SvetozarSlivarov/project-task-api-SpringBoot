package com.project.task.manager.ProjectTaskManager.service;

import com.project.task.manager.ProjectTaskManager.web.validation.VersionPrecondition;

import java.util.Locale;
import java.util.stream.Collectors;

import com.project.task.manager.ProjectTaskManager.domain.Project;
import com.project.task.manager.ProjectTaskManager.domain.ProjectMember;
import com.project.task.manager.ProjectTaskManager.domain.User;
import com.project.task.manager.ProjectTaskManager.domain.TaskStatus;
import com.project.task.manager.ProjectTaskManager.repository.ProjectMemberRepository;
import com.project.task.manager.ProjectTaskManager.repository.ProjectRepository;
import com.project.task.manager.ProjectTaskManager.repository.UserRepository;
import com.project.task.manager.ProjectTaskManager.repository.TaskRepository;
import com.project.task.manager.ProjectTaskManager.web.dto.AddMemberRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.CreateProjectRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.ProjectMemberResponse;
import com.project.task.manager.ProjectTaskManager.web.dto.ProjectResponse;
import com.project.task.manager.ProjectTaskManager.web.dto.ProjectSummaryResponse;
import com.project.task.manager.ProjectTaskManager.web.dto.UpdateProjectRequest;
import com.project.task.manager.ProjectTaskManager.web.error.ConflictException;
import com.project.task.manager.ProjectTaskManager.web.error.ForbiddenException;
import com.project.task.manager.ProjectTaskManager.web.error.NotFoundException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final Clock clock;

    public ProjectService(
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            UserRepository userRepository,
            TaskRepository taskRepository,
            Clock clock
    ) {
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.userRepository = userRepository;
        this.taskRepository = taskRepository;
        this.clock = clock;
    }

    @Transactional
    public ProjectResponse createProject(Long callerId, CreateProjectRequest request) {
        User owner = loadUser(callerId);

        Project project = new Project();
        project.setName(request.name().trim());
        project.setDescription(normalizeDescription(request.description()));
        project.setOwner(owner);

        ProjectMember ownerMembership = new ProjectMember();
        ownerMembership.setProject(project);
        ownerMembership.setUser(owner);
        project.getMembers().add(ownerMembership);

        Project saved = projectRepository.save(project);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<ProjectResponse> listMyProjects(Long callerId, Pageable pageable) {
        Page<Project> projects = projectRepository.findAllByMember(loadUser(callerId), pageable);
        if (projects.isEmpty()) return projects.map(project -> ProjectResponse.from(project, 0));
        var counts = projectMemberRepository.countForProjects(projects.stream().map(Project::getId).toList())
                .stream().collect(Collectors.toMap(
                        ProjectMemberRepository.MemberCount::getProjectId, ProjectMemberRepository.MemberCount::getTotal));
        return projects.map(project -> ProjectResponse.from(project, Math.toIntExact(counts.getOrDefault(project.getId(), 0L))));
    }

    /**
     * Returns a project only if the caller is a member. Non-members get 404 so they
     * cannot distinguish a forbidden project from a non-existent one.
     */
    @Transactional(readOnly = true)
    public ProjectResponse getVisibleProject(Long callerId, Long projectId) {
        Project project = loadProject(projectId);
        requireMember(project, loadUser(callerId));
        return toResponse(project);
    }

    @Transactional(readOnly = true)
    public ProjectSummaryResponse getSummary(Long callerId, Long projectId) {
        Project project = loadProject(projectId);
        User caller = loadUser(callerId);
        requireMember(project, caller);
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        var counts = taskRepository.summarize(projectId, callerId, today);
        return new ProjectSummaryResponse(projectId, counts.getTotalTasks(), counts.getCompletedTasks(),
                counts.getOverdueTasks(), counts.getUndatedTasks(), counts.getMyOpenTasks());
    }

    @Transactional
    public ProjectResponse updateProject(Long callerId, Long projectId, UpdateProjectRequest request, String ifMatch) {
        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
        User caller = loadUser(callerId);
        requireMember(project, caller);
        requireOwner(project, caller);
        VersionPrecondition.requireMatch(ifMatch, project.getVersion());

        project.setName(request.name().trim());
        project.setDescription(normalizeDescription(request.description()));
        return toResponse(projectRepository.saveAndFlush(project));
    }

    @Transactional
    public void deleteProject(Long callerId, Long projectId, String ifMatch) {
        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
        User caller = loadUser(callerId);
        requireMember(project, caller);
        requireOwner(project, caller);
        VersionPrecondition.requireMatch(ifMatch, project.getVersion());

        projectRepository.delete(project);
    }

    @Transactional(readOnly = true)
    public List<ProjectMemberResponse> listMembers(Long callerId, Long projectId) {
        Project project = loadProject(projectId);
        requireMember(project, loadUser(callerId));
        return projectMemberRepository.findAllByProject(project).stream()
                .map(ProjectMemberResponse::from)
                .toList();
    }

    @Transactional
    public ProjectMemberResponse addMember(Long callerId, Long projectId, AddMemberRequest request) {
        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
        User caller = loadUser(callerId);
        requireMember(project, caller);
        requireOwner(project, caller);

        User target = userRepository.findByEmail(request.email().trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("User not found"));

        if (projectMemberRepository.existsByProjectAndUser(project, target)) {
            throw new ConflictException("User is already a member of this project");
        }

        ProjectMember membership = new ProjectMember();
        membership.setProject(project);
        membership.setUser(target);
        return ProjectMemberResponse.from(projectMemberRepository.save(membership));
    }

    @Transactional
    public void removeMember(Long callerId, Long projectId, Long targetUserId) {
        Project project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
        User caller = loadUser(callerId);
        requireMember(project, caller);
        requireOwner(project, caller);

        if (project.getOwner().getId().equals(targetUserId)) {
            throw new ConflictException("The project owner cannot be removed");
        }

        User target = loadUser(targetUserId);
        ProjectMember membership = projectMemberRepository.findByProjectAndUser(project, target)
                .orElseThrow(() -> new NotFoundException("User is not a member of this project"));

        // Unassign this user from any tasks in the project before removing membership.
        projectMemberRepository.unassignUserFromProjectTasks(project, target, clock.instant());
        projectMemberRepository.delete(membership);
    }

    private ProjectResponse toResponse(Project project) {
        return ProjectResponse.from(project, (int) projectMemberRepository.countByProject(project));
    }

    private User loadUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }

    private Project loadProject(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new NotFoundException("Project not found"));
    }

    private void requireMember(Project project, User user) {
        if (!projectMemberRepository.existsByProjectAndUser(project, user)) {
            throw new NotFoundException("Project not found");
        }
    }

    private void requireOwner(Project project, User user) {
        if (!project.getOwner().getId().equals(user.getId())) {
            throw new ForbiddenException("Only the project owner can perform this action");
        }
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
