package com.rootlens.backend.authentication;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request
        .MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result
        .MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String REGISTER_URL =
            "/api/v1/auth/register";

    private static final String LOGIN_URL =
            "/api/v1/auth/login";

    // Generate unique email for each test
    private String generateEmail() {
        return UUID.randomUUID() + "@example.com";
    }

    // Generate registration request
    private String registrationRequest(String email) {

        return """
                {
                    "name": "Test User",
                    "email": "%s",
                    "password": "TestPassword123"
                }
                """.formatted(email);
    }

    // Register a test user
    private void registerUser(String email) throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest(email)))
                .andExpect(status().isCreated());
    }

    // Test 1 - Successful registration
    @Test
    void shouldRegisterUserSuccessfully() throws Exception {

        String email = generateEmail();

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.name").value("Test User"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    // Test 2 - Duplicate email
    @Test
    void shouldRejectDuplicateEmail() throws Exception {

        String email = generateEmail();

        registerUser(email);

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest(email)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Email already registered"));
    }

    // Test 3 - Invalid registration
    @Test
    void shouldRejectInvalidRegistration() throws Exception {

        String request = """
                {
                    "name": "",
                    "email": "invalid-email",
                    "password": "123"
                }
                """;

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.name").exists())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());
    }

    // Test 4 - Successful login
    @Test
    void shouldLoginSuccessfully() throws Exception {

        String email = generateEmail();

        registerUser(email);

        String request = """
                {
                    "email": "%s",
                    "password": "TestPassword123"
                }
                """.formatted(email);

        mockMvc.perform(post(LOGIN_URL)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(cookie().exists("refreshToken"))
                .andExpect(cookie().httpOnly("refreshToken", true));
    }

    // Test 5 - Incorrect password
    @Test
    void shouldRejectIncorrectPassword() throws Exception {

        String email = generateEmail();

        registerUser(email);

        String request = """
                {
                    "email": "%s",
                    "password": "WrongPassword123"
                }
                """.formatted(email);

        mockMvc.perform(post(LOGIN_URL)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password"));
    }
}