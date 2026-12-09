package com.project.task.manager.ProjectTaskManager.service;

import com.project.task.manager.ProjectTaskManager.domain.RefreshToken;
import com.project.task.manager.ProjectTaskManager.domain.User;
import com.project.task.manager.ProjectTaskManager.repository.RefreshTokenRepository;
import com.project.task.manager.ProjectTaskManager.repository.UserRepository;
import com.project.task.manager.ProjectTaskManager.security.JwtService;
import com.project.task.manager.ProjectTaskManager.web.error.UnauthorizedException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class TokenService {
    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final JwtService jwt;
    private final Clock clock;
    private final long refreshTokenTtlSeconds;
    private final SecureRandom random = new SecureRandom();

    public TokenService(RefreshTokenRepository tokens, UserRepository users, JwtService jwt, Clock clock,
                        @Value("${app.jwt.refresh-token-ttl-seconds:604800}") long ttl) {
        if (ttl <= 0 || ttl > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid refresh token TTL");
        this.tokens = tokens;
        this.users = users;
        this.jwt = jwt;
        this.clock = clock;
        this.refreshTokenTtlSeconds = ttl;
    }

    // Only immutable values leave the transaction; JWT generation also happens before commit.
    public record TokenPair(String accessToken, String refreshToken) {
    }

    @Transactional
    public TokenPair issueTokens(Long userId) {
        return issue(lockUser(userId));
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public TokenPair rotateRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) throw invalidToken();
        String hash = hash(rawToken);
        Long userId = tokens.findUserIdByTokenHash(hash).orElseThrow(this::invalidToken);
        // All login/refresh/logout operations acquire the user lock before touching tokens.
        User user = lockUser(userId);
        RefreshToken stored = tokens.findByTokenHash(hash).orElseThrow(this::invalidToken);
        if (!stored.getExpiresAt().isAfter(clock.instant())) {
            tokens.delete(stored);
            throw invalidToken();
        }
        tokens.delete(stored);
        return issue(user);
    }

    @Transactional
    public void logoutAll(Long authenticatedUserId, String rawRefreshToken) {
        Long userId = authenticatedUserId;
        if (userId == null && rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            userId = tokens.findUserIdByTokenHash(hash(rawRefreshToken)).orElse(null);
        }
        if (userId == null) return;
        User user = lockUser(userId);
        if (authenticatedUserId == null && tokens.findByTokenHash(hash(rawRefreshToken)).isEmpty()) return;
        user.setAuthVersion(user.getAuthVersion() + 1);
        tokens.deleteAllByUserId(userId);
    }

    @Scheduled(fixedDelayString = "${app.jwt.cleanup-interval-ms:3600000}")
    @Transactional
    public void deleteExpiredTokens() {
        tokens.deleteExpired(clock.instant());
    }

    public long getRefreshTokenTtlSeconds() {
        return refreshTokenTtlSeconds;
    }

    private TokenPair issue(User user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(hash(raw));
        entity.setExpiresAt(clock.instant().plusSeconds(refreshTokenTtlSeconds));
        tokens.save(entity);
        return new TokenPair(jwt.generateAccessToken(user.getId(), user.getEmail(), user.getAuthVersion()), raw);
    }

    private User lockUser(Long id) {
        return users.findByIdForUpdate(id).orElseThrow(this::invalidToken);
    }

    private UnauthorizedException invalidToken() {
        return new UnauthorizedException("Invalid or expired refresh token");
    }

    private String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
