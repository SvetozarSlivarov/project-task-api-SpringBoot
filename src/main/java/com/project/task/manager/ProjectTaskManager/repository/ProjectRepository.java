package com.project.task.manager.ProjectTaskManager.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.EntityGraph;

import com.project.task.manager.ProjectTaskManager.domain.Project;
import com.project.task.manager.ProjectTaskManager.domain.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectRepository extends JpaRepository<Project, Long> {
    @Override
    @EntityGraph(attributePaths = "owner")
    Optional<Project> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Project p WHERE p.id = :id")
    Optional<Project> findByIdForUpdate(Long id);


    @EntityGraph(attributePaths = "owner")
    @Query("""
        SELECT p FROM Project p
        WHERE EXISTS (
            SELECT 1 FROM ProjectMember pm WHERE pm.project = p AND pm.user = :user
        )
        """)
    Page<Project> findAllByMember(@Param("user") User user, Pageable pageable);
}
