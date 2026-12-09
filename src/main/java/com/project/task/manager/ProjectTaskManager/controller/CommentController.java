package com.project.task.manager.ProjectTaskManager.controller;

import com.project.task.manager.ProjectTaskManager.security.AppUserPrincipal;
import com.project.task.manager.ProjectTaskManager.service.CommentService;
import com.project.task.manager.ProjectTaskManager.web.dto.CommentResponse;
import com.project.task.manager.ProjectTaskManager.web.dto.CreateCommentRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.PageResponse;
import com.project.task.manager.ProjectTaskManager.web.dto.UpdateCommentRequest;
import jakarta.validation.Valid;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects/{projectId}/tasks/{taskId}/comments")
public class CommentController {

    private static final int MAX_PAGE_SIZE = 100;

    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @PostMapping
    public ResponseEntity<CommentResponse> create(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId,
            @Valid @RequestBody CreateCommentRequest request
    ) {
        CommentResponse response = commentService.createComment(principal.getId(), projectId, taskId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public PageResponse<CommentResponse> list(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.ASC, "createdAt", "id")
        );
        return PageResponse.from(
                commentService.listComments(principal.getId(), projectId, taskId, pageable),
                response -> response
        );
    }

    @PutMapping("/{commentId}")
    public CommentResponse update(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId,
            @PathVariable Long commentId,
            @Valid @RequestBody UpdateCommentRequest request,
            @RequestHeader(value = "If-Match", required = false) String ifMatch
    ) {
        return commentService.updateComment(principal.getId(), projectId, taskId, commentId, request, ifMatch);
    }

    @DeleteMapping("/{commentId}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long taskId,
            @PathVariable Long commentId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch
    ) {
        commentService.deleteComment(principal.getId(), projectId, taskId, commentId, ifMatch);
        return ResponseEntity.noContent().build();
    }
}
