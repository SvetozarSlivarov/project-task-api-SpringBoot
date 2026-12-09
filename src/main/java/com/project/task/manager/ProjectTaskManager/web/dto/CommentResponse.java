package com.project.task.manager.ProjectTaskManager.web.dto;

import com.project.task.manager.ProjectTaskManager.domain.Comment;

import java.time.Instant;

public record CommentResponse(
        Long id,
        long version,
        Long taskId,
        Long authorId,
        String authorDisplayName,
        String content,
        Instant createdAt,
        Instant updatedAt
) {
    public static CommentResponse from(Comment comment) {
        return new CommentResponse(
                comment.getId(),
                comment.getVersion(),
                comment.getTask().getId(),
                comment.getAuthor().getId(),
                comment.getAuthor().getDisplayName(),
                comment.getContent(),
                comment.getCreatedAt(),
                comment.getUpdatedAt()
        );
    }
}
