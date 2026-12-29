package com.rootlens.backend.security;

import com.rootlens.backend.webhook.security.WebhookAuthenticationService;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final SecurityExceptionHandler securityExceptionHandler;

    private final WebhookAuthenticationService
            webhookAuthenticationService;

    // 1. Grafana webhook security
    @Bean
    @Order(1)
    public SecurityFilterChain webhookSecurityFilterChain(
            HttpSecurity http) throws Exception {

        http
                .securityMatcher("/api/v1/webhooks/alerts/**")

                // Webhooks authenticate through a dedicated secret
                .csrf(csrf -> csrf.disable())

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/webhooks/alerts/{projectId}"
                        )
                        .access((authentication, context) -> {

                            String projectId = context
                                    .getVariables()
                                    .get("projectId");

                            String secret = context
                                    .getRequest()
                                    .getHeader("X-Webhook-Secret");

                            boolean authenticated =
                                    webhookAuthenticationService
                                            .authenticate(
                                                    projectId,
                                                    secret
                                            );

                            return new AuthorizationDecision(
                                    authenticated
                            );
                        })

                        .anyRequest().denyAll()
                )

                .exceptionHandling(exception -> exception

                        .authenticationEntryPoint(
                                (request, response, ex) -> {

                                    response.setStatus(
                                            HttpServletResponse.SC_UNAUTHORIZED
                                    );

                                    response.setContentType(
                                            "application/json"
                                    );

                                    response.getWriter().write("""
                                    {
                                      "status": 401,
                                      "error": "Unauthorized",
                                      "message": "Invalid webhook credentials"
                                    }
                                    """);
                                }
                        )

                        .accessDeniedHandler(
                                securityExceptionHandler
                        )
                );

        return http.build();
    }

    // 2. Regular application security
    @Bean
    @Order(2)
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
                // CORS configuration
                .cors(Customizer.withDefaults())

                // CSRF configuration
                .csrf(csrf -> csrf
                        .csrfTokenRepository(
                                new CookieCsrfTokenRepository()
                        )
                        .ignoringRequestMatchers(
                                "/api/v1/auth/register"
                        )
                )

                // Stateless authentication
                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                // Security exception handling
                .exceptionHandling(exception -> exception

                        .authenticationEntryPoint(
                                securityExceptionHandler
                        )

                        .accessDeniedHandler(
                                securityExceptionHandler
                        )
                )

                // API permissions
                .authorizeHttpRequests(auth -> auth

                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/logout"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/auth/csrf",
                                "/actuator/health"
                        ).permitAll()

                        .anyRequest().authenticated()
                )

                // JWT authentication
                .oauth2ResourceServer(oauth2 -> oauth2

                        .jwt(Customizer.withDefaults())

                        .authenticationEntryPoint(
                                securityExceptionHandler
                        )

                        .accessDeniedHandler(
                                securityExceptionHandler
                        )
                );

        return http.build();
    }
}