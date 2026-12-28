package com.rootlens.backend.authentication.service;

import com.rootlens.backend.authentication.dto.LoginRequest;
import com.rootlens.backend.authentication.dto.RegisterRequest;
import com.rootlens.backend.authentication.dto.RegisterResponse;
import com.rootlens.backend.authentication.dto.UserResponse;
import com.rootlens.backend.authentication.entity.User;
import com.rootlens.backend.authentication.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import com.rootlens.backend.authentication.dto.UserResponse;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;

    // User registration
    @Transactional
    public RegisterResponse register(RegisterRequest request) {

        // Normalize email
        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        // Check duplicate email
        if (userRepository.existsByEmail(email)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email already registered"
            );
        }

        // Validate BCrypt password byte limit
        if (request.password()
                .getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password cannot exceed 72 bytes"
            );
        }

        // Hash password
        String hashedPassword = passwordEncoder.encode(
                request.password()
        );

        // Create user
        User user = new User(
                request.name().trim(),
                email,
                hashedPassword
        );

        // Save user and generate timestamps
        User savedUser = userRepository.saveAndFlush(user);

        // Return registration response
        return new RegisterResponse(
                savedUser.getId(),
                savedUser.getName(),
                savedUser.getEmail(),
                savedUser.getRole(),
                savedUser.getCreatedAt()
        );
    }

    // User login
    @Transactional
    public RefreshTokenService.TokenPair login(
            LoginRequest request) {

        // Normalize email
        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        // Validate password byte length
        if (request.password()
                .getBytes(StandardCharsets.UTF_8).length > 72) {

            throw invalidCredentials();
        }

        // Find registered user
        User user = userRepository.findByEmail(email)
                .orElseThrow(this::invalidCredentials);

        // Verify password
        if (!passwordEncoder.matches(
                request.password(),
                user.getPasswordHash())) {

            throw invalidCredentials();
        }

        // Check account status
        if (!user.isEnabled()) {
            throw invalidCredentials();
        }

        // Generate access and refresh tokens
        return refreshTokenService.createTokenPair(user);
    }

    // Generic authentication exception
    private ResponseStatusException invalidCredentials() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid email or password"
        );
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(UUID userId) {

        User user = userRepository.findById(userId)
                .filter(User::isEnabled)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User account unavailable"
                ));

        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getCreatedAt()
        );
    }
}