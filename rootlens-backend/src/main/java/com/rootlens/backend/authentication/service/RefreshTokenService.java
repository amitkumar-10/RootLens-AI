package com.rootlens.backend.authentication.service;

import com.rootlens.backend.authentication.entity.RefreshToken;
import com.rootlens.backend.authentication.entity.User;
import com.rootlens.backend.authentication.repository.RefreshTokenRepository;
import com.rootlens.backend.security.JwtService;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;

    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    // Generate secure random refresh token
    private String generateToken() {

        byte[] bytes = new byte[32];

        secureRandom.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    // Hash refresh token using SHA-256
    private String hashToken(String token) {

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    token.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException e) {

            throw new IllegalStateException(
                    "SHA-256 algorithm unavailable", e
            );
        }
    }

    // Generate access and refresh tokens during login
    @Transactional
    public TokenPair createTokenPair(User user) {

        Instant expiresAt =
                Instant.now().plusSeconds(refreshExpiration);

        String accessToken =
                jwtService.generateAccessToken(user);

        String refreshToken = issueToken(
                user,
                UUID.randomUUID(),
                expiresAt
        );

        return new TokenPair(
                accessToken,
                refreshToken,
                expiresAt
        );
    }

    // Store hashed refresh token in database
    private String issueToken(
            User user,
            UUID familyId,
            Instant expiresAt) {

        String rawToken = generateToken();

        RefreshToken refreshToken = new RefreshToken(
                hashToken(rawToken),
                user,
                familyId,
                expiresAt
        );

        refreshTokenRepository.save(refreshToken);

        return rawToken;
    }

    // Validate and rotate refresh token
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public TokenPair rotateRefreshToken(String rawToken) {

        // Check missing token
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }

        // Find refresh token
        RefreshToken oldToken = refreshTokenRepository
                .findByTokenHash(hashToken(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);

        // Detect token reuse
        if (oldToken.isRevoked()) {

            refreshTokenRepository.revokeByFamilyId(
                    oldToken.getFamilyId()
            );

            throw new InvalidRefreshTokenException();
        }

        // Check expiration
        if (oldToken.isExpired()) {
            throw new InvalidRefreshTokenException();
        }

        User user = oldToken.getUser();

        // Check account status
        if (!user.isEnabled()) {

            refreshTokenRepository.revokeAllByUserId(
                    user.getId()
            );

            throw new InvalidRefreshTokenException();
        }

        // Revoke previous refresh token
        oldToken.revoke();

        // Generate new access token
        String accessToken =
                jwtService.generateAccessToken(user);

        // Generate replacement refresh token
        String refreshToken = issueToken(
                user,
                oldToken.getFamilyId(),
                oldToken.getExpiresAt()
        );

        return new TokenPair(
                accessToken,
                refreshToken,
                oldToken.getExpiresAt()
        );
    }

    // Logout from current device
    @Transactional
    public void revokeRefreshToken(String rawToken) {

        if (rawToken == null || rawToken.isBlank()) {
            return;
        }

        refreshTokenRepository
                .findByTokenHash(hashToken(rawToken))
                .ifPresent(token ->
                        refreshTokenRepository.revokeByFamilyId(
                                token.getFamilyId()
                        )
                );
    }

    // Logout from all devices
    @Transactional
    public void revokeAllTokens(UUID userId) {

        refreshTokenRepository.revokeAllByUserId(userId);
    }

    // Internal token response
    public record TokenPair(
            String accessToken,
            String refreshToken,
            Instant refreshExpiresAt
    ) {
        @Override
        public String toString() {
            return "TokenPair[REDACTED]";
        }
    }

    // Custom refresh token exception
    private static class InvalidRefreshTokenException
            extends ResponseStatusException {

        public InvalidRefreshTokenException() {

            super(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid or expired refresh token"
            );
        }
    }
}