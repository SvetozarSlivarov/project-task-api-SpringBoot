package com.project.task.manager.ProjectTaskManager.web.dto;

public record ProjectSummaryResponse(
        Long projectId,
        long totalTasks,
        long completedTasks,
        long overdueTasks,
        long undatedTasks,
        long myOpenTasks
) {
}
