package com.project.task.manager.ProjectTaskManager.controller;

import com.project.task.manager.ProjectTaskManager.domain.User;
import com.project.task.manager.ProjectTaskManager.security.AppUserPrincipal;
import com.project.task.manager.ProjectTaskManager.service.UserService;
import com.project.task.manager.ProjectTaskManager.web.dto.UserResponse;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AppUserPrincipal principal) {
        User user = userService.getById(principal.getId());
        return UserResponse.from(user);
    }

    @GetMapping("/lookup")
    public UserResponse lookup(@RequestParam String email) {
        return UserResponse.from(userService.lookupByEmail(email));
    }
}
