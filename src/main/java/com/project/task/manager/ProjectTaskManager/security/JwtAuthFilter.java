package com.project.task.manager.ProjectTaskManager.security;

import com.project.task.manager.ProjectTaskManager.repository.UserRepository;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository users;

    public JwtAuthFilter(JwtService jwtService, UserRepository users) {
        this.jwtService = jwtService;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain
    ) throws ServletException, IOException {
        String token = extractFromCookie(request, "access_token");
        if (token != null) {
            try {
                Claims claims = jwtService.parseAccessToken(token);
                Long userId = Long.parseLong(claims.getSubject());
                Long version = claims.get("ver", Long.class);
                var user = users.findById(userId).orElse(null);
                if (user == null || version == null || user.getAuthVersion() != version) {
                    chain.doFilter(request, response);
                    return;
                }
                String email = user.getEmail();

                AppUserPrincipal principal = new AppUserPrincipal(userId, email);
                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(principal, null, List.of());
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (JwtException | NumberFormatException ignored) {
                // invalid token — proceed unauthenticated
            }
        }
        chain.doFilter(request, response);
    }

    private String extractFromCookie(HttpServletRequest request, String name) {
        if (request.getCookies() == null) return null;
        return Arrays.stream(request.getCookies())
                .filter(c -> name.equals(c.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }
}
