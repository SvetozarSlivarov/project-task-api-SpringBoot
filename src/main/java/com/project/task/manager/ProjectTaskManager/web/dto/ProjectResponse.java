package com.project.task.manager.ProjectTaskManager.web.dto;

import com.project.task.manager.ProjectTaskManager.domain.Project;

import java.time.Instant;

public record ProjectResponse(
    Long id,
    long version,
    String name,
    String description,
    Long ownerId,
    int memberCount,
    Instant createdAt,
    Instant updatedAt
) {
    public static ProjectResponse from(Project project, int memberCount) {
        return new ProjectResponse(
            project.getId(),
            project.getVersion(),
            project.getName(),
            project.getDescription(),
            project.getOwner().getId(),
            memberCount,
            project.getCreatedAt(),
            project.getUpdatedAt()
        );
    }
}
