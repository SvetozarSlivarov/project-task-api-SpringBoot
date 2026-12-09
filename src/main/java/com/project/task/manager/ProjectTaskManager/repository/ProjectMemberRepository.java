package com.project.task.manager.ProjectTaskManager.repository;

import java.time.Instant;

import org.springframework.data.jpa.repository.EntityGraph;

import com.project.task.manager.ProjectTaskManager.domain.Project;
import com.project.task.manager.ProjectTaskManager.domain.ProjectMember;
import com.project.task.manager.ProjectTaskManager.domain.User;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, Long> {

    boolean existsByProjectAndUser(Project project, User user);

    Optional<ProjectMember> findByProjectAndUser(Project project, User user);

    @EntityGraph(attributePaths = "user")
    List<ProjectMember> findAllByProject(Project project);

    long countByProject(Project project);

    interface MemberCount {
        Long getProjectId();

        long getTotal();
    }

    @Query("SELECT pm.project.id AS projectId, COUNT(pm) AS total FROM ProjectMember pm WHERE pm.project.id IN :ids GROUP BY pm.project.id")
    List<MemberCount> countForProjects(@Param("ids") List<Long> ids);

    @Modifying
    @Query("UPDATE Task t SET t.assignee = null, t.updatedAt = :now, t.version = t.version + 1 WHERE t.project = :project AND t.assignee = :user")
    void unassignUserFromProjectTasks(@Param("project") Project project, @Param("user") User user, @Param("now") Instant now);
}
