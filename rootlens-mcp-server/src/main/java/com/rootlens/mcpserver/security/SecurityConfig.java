package com.rootlens.mcpserver.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

import org.springframework.security.web.SecurityFilterChain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // 1. Configure endpoint security
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/mcp")
                )

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .formLogin(AbstractHttpConfigurer::disable)

                .httpBasic(AbstractHttpConfigurer::disable)

                .logout(AbstractHttpConfigurer::disable)

                .authorizeHttpRequests(auth -> auth

                        .requestMatchers("/actuator/health")
                        .permitAll()

                        .requestMatchers("/mcp")
                        .hasAuthority("MCP_ACCESS")

                        .anyRequest()
                        .denyAll()
                )

                .oauth2ResourceServer(oauth2 -> oauth2
                        .opaqueToken(Customizer.withDefaults())
                );

        return http.build();
    }

    // 2. Validate backend service token
    @Bean
    public OpaqueTokenIntrospector tokenIntrospector(
            @Value("${app.mcp.service-token}") String serviceToken) {

        if (serviceToken == null ||
                serviceToken.isBlank() ||
                serviceToken.length() < 32) {

            throw new IllegalStateException(
                    "MCP service token is missing or too short"
            );
        }

        byte[] expectedToken =
                serviceToken.getBytes(StandardCharsets.UTF_8);

        return token -> {

            boolean valid = MessageDigest.isEqual(
                    expectedToken,
                    token.getBytes(StandardCharsets.UTF_8)
            );

            if (!valid) {
                throw new BadOpaqueTokenException(
                        "Invalid MCP service token"
                );
            }

            return new DefaultOAuth2AuthenticatedPrincipal(
                    "rootlens-backend",
                    Map.of("sub", "rootlens-backend"),
                    List.of(
                            new SimpleGrantedAuthority("MCP_ACCESS")
                    )
            );
        };
    }
}