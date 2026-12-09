package com.project.task.manager.ProjectTaskManager.service;

import com.project.task.manager.ProjectTaskManager.web.validation.VersionPrecondition;

import com.project.task.manager.ProjectTaskManager.domain.Comment;
import com.project.task.manager.ProjectTaskManager.domain.Project;
import com.project.task.manager.ProjectTaskManager.domain.Task;
import com.project.task.manager.ProjectTaskManager.domain.User;
import com.project.task.manager.ProjectTaskManager.repository.CommentRepository;
import com.project.task.manager.ProjectTaskManager.repository.ProjectMemberRepository;
import com.project.task.manager.ProjectTaskManager.repository.ProjectRepository;
import com.project.task.manager.ProjectTaskManager.repository.TaskRepository;
import com.project.task.manager.ProjectTaskManager.repository.UserRepository;
import com.project.task.manager.ProjectTaskManager.web.dto.CommentResponse;
import com.project.task.manager.ProjectTaskManager.web.dto.CreateCommentRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.UpdateCommentRequest;
import com.project.task.manager.ProjectTaskManager.web.error.ForbiddenException;
import com.project.task.manager.ProjectTaskManager.web.error.NotFoundException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CommentService {

    private final CommentRepository commentRepository;
    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;

    public CommentService(
            CommentRepository commentRepository,
            TaskRepository taskRepository,
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            UserRepository userRepository
    ) {
        this.commentRepository = commentRepository;
        this.taskRepository = taskRepository;
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CommentResponse createComment(Long callerId, Long projectId, Long taskId, CreateCommentRequest request) {
        Task task = loadVisibleTask(callerId, projectId, taskId, true);
        User caller = loadUser(callerId);

        Comment comment = new Comment();
        comment.setTask(task);
        comment.setAuthor(caller);
        comment.setContent(request.content().trim());
        return CommentResponse.from(commentRepository.save(comment));
    }

    @Transactional(readOnly = true)
    public Page<CommentResponse> listComments(Long callerId, Long projectId, Long taskId, Pageable pageable) {
        Task task = loadVisibleTask(callerId, projectId, taskId, false);
        return commentRepository.findAllByTask(task, pageable).map(CommentResponse::from);
    }

    @Transactional
    public CommentResponse updateComment(
            Long callerId, Long projectId, Long taskId, Long commentId, UpdateCommentRequest request, String ifMatch
    ) {
        Task task = loadVisibleTask(callerId, projectId, taskId, true);
        Comment comment = loadComment(task, commentId);
        requireAuthor(comment, callerId);
        VersionPrecondition.requireMatch(ifMatch, comment.getVersion());

        comment.setContent(request.content().trim());
        // Flush the lifecycle callback before mapping the updated timestamp.
        return CommentResponse.from(commentRepository.saveAndFlush(comment));
    }

    @Transactional
    public void deleteComment(Long callerId, Long projectId, Long taskId, Long commentId, String ifMatch) {
        Task task = loadVisibleTask(callerId, projectId, taskId, true);
        Comment comment = loadComment(task, commentId);
        requireAuthor(comment, callerId);
        VersionPrecondition.requireMatch(ifMatch, comment.getVersion());
        commentRepository.delete(comment);
    }

    private Task loadVisibleTask(Long callerId, Long projectId, Long taskId, boolean forUpdate) {
        Project project = (forUpdate ? projectRepository.findByIdForUpdate(projectId) : projectRepository.findById(projectId))
                .orElseThrow(() -> new NotFoundException("Project not found"));
        if (!projectMemberRepository.existsByProjectAndUser(project, loadUser(callerId))) {
            throw new NotFoundException("Project not found");
        }
        return taskRepository.findByIdAndProject(taskId, project)
                .orElseThrow(() -> new NotFoundException("Task not found"));
    }

    private Comment loadComment(Task task, Long commentId) {
        return commentRepository.findByIdAndTask(commentId, task)
                .orElseThrow(() -> new NotFoundException("Comment not found"));
    }

    private void requireAuthor(Comment comment, Long callerId) {
        if (!comment.getAuthor().getId().equals(callerId)) {
            throw new ForbiddenException("Only the comment author can perform this action");
        }
    }

    private User loadUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found"));
    }
}
