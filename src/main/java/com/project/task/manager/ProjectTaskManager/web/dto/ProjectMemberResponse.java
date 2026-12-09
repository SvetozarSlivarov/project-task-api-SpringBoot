package com.project.task.manager.ProjectTaskManager.web.dto;

import com.project.task.manager.ProjectTaskManager.domain.ProjectMember;

import java.time.Instant;

public record ProjectMemberResponse(
        Long userId,
        String displayName,
        String email,
        Instant joinedAt
) {
    public static ProjectMemberResponse from(ProjectMember member) {
        return new ProjectMemberResponse(
                member.getUser().getId(),
                member.getUser().getDisplayName(),
                member.getUser().getEmail(),
                member.getJoinedAt()
        );
    }
}
