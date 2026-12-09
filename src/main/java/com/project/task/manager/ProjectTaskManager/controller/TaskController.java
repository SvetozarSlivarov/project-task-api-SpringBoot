package com.project.task.manager.ProjectTaskManager.controller;

import com.project.task.manager.ProjectTaskManager.security.AppUserPrincipal;
import com.project.task.manager.ProjectTaskManager.service.TaskService;
import com.project.task.manager.ProjectTaskManager.web.dto.*;
import jakarta.validation.Valid;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects/{projectId}/tasks")
public class TaskController {

    private static final int MAX_PAGE_SIZE = 100;

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @PostMapping
    public ResponseEntity<TaskResponse> create(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody CreateTaskRequest request
    ) {
        TaskResponse response = taskService.createTask(principal.getId(), projectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public PageResponse<TaskResponse> list(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @ModelAttribute TaskFilterRequest filters,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE)
        );
        return PageResponse.from(
                taskService.listTasks(principal.getId(), projectId, filters, sort, pageable),
                response -> response
        );
    }

    @GetMapping("/{taskId}")
    public TaskResponse get(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId
    ) {
        return taskService.getTask(principal.getId(), projectId, taskId);
    }

    @PutMapping("/{taskId}")
    public TaskResponse update(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId,
            @Valid @RequestBody UpdateTaskRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch
    ) {
        return taskService.updateTask(principal.getId(), projectId, taskId, request, ifMatch);
    }

    @PatchMapping("/{taskId}/status")
    public TaskResponse updateStatus(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId,
            @Valid @RequestBody UpdateTaskStatusRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch
    ) {
        return taskService.updateStatus(principal.getId(), projectId, taskId, request, ifMatch);
    }

    @DeleteMapping("/{taskId}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch
    ) {
        taskService.deleteTask(principal.getId(), projectId, taskId, ifMatch);
        return ResponseEntity.noContent().build();
    }
}
