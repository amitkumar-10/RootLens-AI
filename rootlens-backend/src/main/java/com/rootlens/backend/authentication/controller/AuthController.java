package com.rootlens.backend.authentication.controller;

import com.rootlens.backend.authentication.dto.LoginRequest;
import com.rootlens.backend.authentication.dto.LoginResponse;
import com.rootlens.backend.authentication.dto.RegisterRequest;
import com.rootlens.backend.authentication.dto.RegisterResponse;
import com.rootlens.backend.authentication.dto.UserResponse;
import com.rootlens.backend.authentication.service.AuthService;
import com.rootlens.backend.authentication.service.RefreshTokenService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;

    @Value("${jwt.expiration}")
    private long accessExpiration;

    @Value("${app.cookie.secure}")
    private boolean secureCookie;

    // 1. User Registration
    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(
            @Valid @RequestBody RegisterRequest request) {

        RegisterResponse response = authService.register(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // 2. User Login
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request) {

        RefreshTokenService.TokenPair tokens =
                authService.login(request);

        return buildTokenResponse(tokens);
    }

    // 3. Get CSRF Token
    @GetMapping("/csrf")
    public CsrfToken csrf(CsrfToken csrfToken) {
        return csrfToken;
    }

    // 4. Refresh Access Token
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refreshToken(
            @CookieValue(
                    name = "refreshToken",
                    required = false
            ) String refreshToken) {

        RefreshTokenService.TokenPair tokens =
                refreshTokenService.rotateRefreshToken(refreshToken);

        return buildTokenResponse(tokens);
    }

    // 5. Get Current User Profile
    @GetMapping("/me")
    public ResponseEntity<UserResponse> getCurrentUser(
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        UserResponse response =
                authService.getCurrentUser(userId);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    // 6. Logout Current Device
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(
                    name = "refreshToken",
                    required = false
            ) String refreshToken) {

        refreshTokenService.revokeRefreshToken(refreshToken);

        return ResponseEntity.noContent()
                .header(
                        HttpHeaders.SET_COOKIE,
                        clearRefreshTokenCookie().toString()
                )
                .build();
    }

    // 7. Logout All Devices
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        refreshTokenService.revokeAllTokens(userId);

        return ResponseEntity.noContent()
                .header(
                        HttpHeaders.SET_COOKIE,
                        clearRefreshTokenCookie().toString()
                )
                .build();
    }

    // Helper method to build login and refresh responses
    private ResponseEntity<LoginResponse> buildTokenResponse(
            RefreshTokenService.TokenPair tokens) {

        long remainingSeconds = Math.max(
                0,
                Duration.between(
                        Instant.now(),
                        tokens.refreshExpiresAt()
                ).getSeconds()
        );

        ResponseCookie cookie = ResponseCookie
                .from("refreshToken", tokens.refreshToken())
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(remainingSeconds)
                .build();

        LoginResponse response = new LoginResponse(
                tokens.accessToken(),
                "Bearer",
                accessExpiration
        );

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    // Helper method to delete refresh token cookie
    private ResponseCookie clearRefreshTokenCookie() {

        return ResponseCookie
                .from("refreshToken", "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(0)
                .build();
    }
}