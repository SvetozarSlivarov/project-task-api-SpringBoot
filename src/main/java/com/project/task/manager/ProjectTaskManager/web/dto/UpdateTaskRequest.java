package com.project.task.manager.ProjectTaskManager.web.dto;

import com.project.task.manager.ProjectTaskManager.domain.TaskPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record UpdateTaskRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 300, message = "Title must be at most 300 characters")
        String title,

        @Size(max = 10000, message = "Description must be at most 10000 characters")
        String description,

        @NotNull(message = "Priority is required")
        TaskPriority priority,

        Long assigneeId,

        LocalDate dueDate
) {
}
