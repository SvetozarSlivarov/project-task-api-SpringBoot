package com.project.task.manager.ProjectTaskManager.web.dto;

import com.project.task.manager.ProjectTaskManager.domain.Task;
import com.project.task.manager.ProjectTaskManager.domain.TaskPriority;
import com.project.task.manager.ProjectTaskManager.domain.TaskStatus;

import java.time.Instant;
import java.time.LocalDate;

public record TaskResponse(
        Long id,
        long version,
        Long projectId,
        String title,
        String description,
        TaskStatus status,
        TaskPriority priority,
        Long assigneeId,
        Long createdById,
        String createdByDisplayName,
        LocalDate dueDate,
        boolean overdue,
        Instant createdAt,
        Instant updatedAt
) {
    public static TaskResponse from(Task task, LocalDate today) {
        boolean overdue = task.getDueDate() != null
                && task.getStatus() != TaskStatus.DONE
                && task.getDueDate().isBefore(today);
        return new TaskResponse(
                task.getId(),
                task.getVersion(),
                task.getProject().getId(),
                task.getTitle(),
                task.getDescription(),
                task.getStatus(),
                task.getPriority(),
                task.getAssignee() != null ? task.getAssignee().getId() : null,
                task.getCreatedBy().getId(),
                task.getCreatedBy().getDisplayName(),
                task.getDueDate(),
                overdue,
                task.getCreatedAt(),
                task.getUpdatedAt()
        );
    }
}
