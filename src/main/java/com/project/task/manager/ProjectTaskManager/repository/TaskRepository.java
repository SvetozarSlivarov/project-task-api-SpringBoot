package com.project.task.manager.ProjectTaskManager.repository;

import com.project.task.manager.ProjectTaskManager.domain.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {
    interface Summary {
        long getTotalTasks();
        long getCompletedTasks();
        long getOverdueTasks();
        long getUndatedTasks();
        long getMyOpenTasks();
    }
    @Query(value = """
        SELECT COUNT(*) AS totalTasks,
          COALESCE(SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END), 0) AS completedTasks,
          COALESCE(SUM(CASE WHEN due_date < :today AND status <> 'DONE' THEN 1 ELSE 0 END), 0) AS overdueTasks,
          COALESCE(SUM(CASE WHEN due_date IS NULL THEN 1 ELSE 0 END), 0) AS undatedTasks,
          COALESCE(SUM(CASE WHEN assignee_id = :callerId AND status <> 'DONE' THEN 1 ELSE 0 END), 0) AS myOpenTasks
        FROM tasks WHERE project_id = :projectId
        """, nativeQuery = true)
    Summary summarize(@Param("projectId") Long projectId, @Param("callerId") Long callerId, @Param("today") LocalDate today);


    @Override
    @EntityGraph(attributePaths = {"createdBy", "assignee"})
    Page<Task> findAll(Specification<Task> specification, Pageable pageable);

    @EntityGraph(attributePaths = {"createdBy", "assignee"})
    Optional<Task> findByIdAndProject(Long id, Project project);

    @EntityGraph(attributePaths = {"createdBy", "assignee"})
    Page<Task> findAllByProject(Project project, Pageable pageable);

    long countByProject(Project project);

    long countByProjectAndStatus(Project project, TaskStatus status);

    long countByProjectAndDueDateIsNull(Project project);

    @Query("""
        SELECT COUNT(t) FROM Task t
        WHERE t.project = :project
          AND t.dueDate < :today
          AND t.status <> com.project.task.manager.ProjectTaskManager.domain.TaskStatus.DONE
        """)
    long countOverdue(@Param("project") Project project, @Param("today") LocalDate today);

    @Query("""
        SELECT COUNT(t) FROM Task t
        WHERE t.project = :project
          AND t.assignee = :user
          AND t.status <> com.project.task.manager.ProjectTaskManager.domain.TaskStatus.DONE
        """)
    long countMyOpenTasks(@Param("project") Project project, @Param("user") User user);
}
