package com.project.task.manager.ProjectTaskManager.controller;

import com.project.task.manager.ProjectTaskManager.domain.User;
import com.project.task.manager.ProjectTaskManager.security.AuthCookies;
import com.project.task.manager.ProjectTaskManager.security.JwtService;
import com.project.task.manager.ProjectTaskManager.security.AppUserPrincipal;
import com.project.task.manager.ProjectTaskManager.service.TokenService;
import com.project.task.manager.ProjectTaskManager.service.UserService;
import com.project.task.manager.ProjectTaskManager.web.dto.LoginRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.RegisterRequest;
import com.project.task.manager.ProjectTaskManager.web.dto.UserResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.*;
import java.util.Arrays;
import java.util.Locale;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserService userService;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwt;
    private final TokenService tokens;
    private final AuthCookies cookies;
    private final CsrfTokenRepository csrf;

    public AuthController(UserService userService, AuthenticationManager authenticationManager, JwtService jwt,
                          TokenService tokens, AuthCookies cookies, CsrfTokenRepository csrf) {
        this.userService = userService;
        this.authenticationManager = authenticationManager;
        this.jwt = jwt;
        this.tokens = tokens;
        this.cookies = cookies;
        this.csrf = csrf;
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(userService.register(request)));
    }

    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        Authentication auth = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(
            body.email().trim().toLowerCase(Locale.ROOT), body.password()));
        AppUserPrincipal principal = (AppUserPrincipal) auth.getPrincipal();
        User user = userService.getById(principal.getId());
        setTokens(response, tokens.issueTokens(user.getId()));
        csrf.saveToken(null, request, response);
        return UserResponse.from(user);
    }

    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(HttpServletRequest request, HttpServletResponse response) {
        setTokens(response, tokens.rotateRefreshToken(extractCookie(request, "refresh_token")));
        return ResponseEntity.noContent().build();
    }

    /** Logout invalidates every device's access and refresh tokens. CSRF is required even after access expiry. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        Long userId = authentication != null && authentication.getPrincipal() instanceof AppUserPrincipal principal
            ? principal.getId() : null;
        tokens.logoutAll(userId, extractCookie(request, "refresh_token"));
        cookies.clear(response);
        csrf.saveToken(null, request, response);
        return ResponseEntity.noContent().build();
    }

    private void setTokens(HttpServletResponse response, TokenService.TokenPair pair) {
        cookies.set(response, "access_token", pair.accessToken(), jwt.getAccessTokenTtlSeconds());
        cookies.set(response, "refresh_token", pair.refreshToken(), tokens.getRefreshTokenTtlSeconds());
    }

    private String extractCookie(HttpServletRequest request, String name) {
        if (request.getCookies() == null) return null;
        return Arrays.stream(request.getCookies()).filter(c -> name.equals(c.getName())).map(Cookie::getValue).findFirst().orElse(null);
    }
}
