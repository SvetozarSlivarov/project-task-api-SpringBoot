package com.project.task.manager.ProjectTaskManager.repository;

import com.project.task.manager.ProjectTaskManager.domain.Comment;
import com.project.task.manager.ProjectTaskManager.domain.Task;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    Page<Comment> findAllByTask(Task task, Pageable pageable);

    Optional<Comment> findByIdAndTask(Long id, Task task);
}
