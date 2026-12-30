package com.rootlens.backend.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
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
public class InternalApiSecurityConfig {

    @Bean
    @Order(0)
    public SecurityFilterChain internalApiSecurityFilterChain(
            HttpSecurity http,
            @Value("${app.internal.service-token}")
            String serviceToken) throws Exception {

        if (serviceToken.isBlank() ||
                serviceToken.length() < 32) {

            throw new IllegalStateException(
                    "Invalid backend internal service token"
            );
        }

        byte[] expectedToken =
                serviceToken.getBytes(StandardCharsets.UTF_8);

        OpaqueTokenIntrospector introspector = token -> {

            boolean valid = MessageDigest.isEqual(
                    expectedToken,
                    token.getBytes(StandardCharsets.UTF_8)
            );

            if (!valid) {

                throw new BadOpaqueTokenException(
                        "Invalid internal service token"
                );
            }

            return new DefaultOAuth2AuthenticatedPrincipal(
                    "rootlens-mcp-server",
                    Map.of("sub", "rootlens-mcp-server"),
                    List.of(
                            new SimpleGrantedAuthority("INTERNAL_ACCESS")
                    )
            );
        };

        http
                .securityMatcher("/internal/**")

                .csrf(AbstractHttpConfigurer::disable)

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .formLogin(AbstractHttpConfigurer::disable)

                .httpBasic(AbstractHttpConfigurer::disable)

                .logout(AbstractHttpConfigurer::disable)

                .authorizeHttpRequests(auth -> auth
                        .anyRequest()
                        .hasAuthority("INTERNAL_ACCESS")
                )

                .oauth2ResourceServer(oauth2 -> oauth2
                        .opaqueToken(opaque -> opaque
                                .introspector(introspector)
                        )
                );

        return http.build();
    }
}