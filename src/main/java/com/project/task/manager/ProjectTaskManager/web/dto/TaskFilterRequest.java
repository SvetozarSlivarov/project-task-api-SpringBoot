package com.project.task.manager.ProjectTaskManager.web.dto;

import com.project.task.manager.ProjectTaskManager.domain.TaskPriority;
import com.project.task.manager.ProjectTaskManager.domain.TaskStatus;
import jakarta.validation.constraints.Positive;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

public record TaskFilterRequest(
        TaskStatus status,
        TaskPriority priority,
        @Positive(message = "Assignee id must be positive") Long assigneeId,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDateFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDateTo,
        Boolean overdue,
        String search
) {
}
