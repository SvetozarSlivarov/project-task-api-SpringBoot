package com.project.task.manager.ProjectTaskManager.controller;

import com.project.task.manager.ProjectTaskManager.security.AppUserPrincipal;
import com.project.task.manager.ProjectTaskManager.service.ProjectService;
import com.project.task.manager.ProjectTaskManager.web.dto.*;
import jakarta.validation.Valid;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private static final int MAX_PAGE_SIZE = 100;

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    public ResponseEntity<ProjectResponse> create(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @Valid @RequestBody CreateProjectRequest request
    ) {
        ProjectResponse response = projectService.createProject(principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public PageResponse<ProjectResponse> list(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"))
        );
        return PageResponse.from(
                projectService.listMyProjects(principal.getId(), pageable),
                response -> response
        );
    }

    @GetMapping("/{projectId}")
    public ProjectResponse get(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return projectService.getVisibleProject(principal.getId(), projectId);
    }

    @PutMapping("/{projectId}")
    public ProjectResponse update(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody UpdateProjectRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch
    ) {
        return projectService.updateProject(principal.getId(), projectId, request, ifMatch);
    }

    @GetMapping("/{projectId}/summary")
    public ProjectSummaryResponse summary(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return projectService.getSummary(principal.getId(), projectId);
    }

    @DeleteMapping("/{projectId}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch
    ) {
        projectService.deleteProject(principal.getId(), projectId, ifMatch);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{projectId}/members")
    public List<ProjectMemberResponse> listMembers(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return projectService.listMembers(principal.getId(), projectId);
    }

    @PostMapping("/{projectId}/members")
    public ResponseEntity<ProjectMemberResponse> addMember(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody AddMemberRequest request
    ) {
        ProjectMemberResponse member = projectService.addMember(principal.getId(), projectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(member);
    }

    @DeleteMapping("/{projectId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long userId
    ) {
        projectService.removeMember(principal.getId(), projectId, userId);
        return ResponseEntity.noContent().build();
    }
}
