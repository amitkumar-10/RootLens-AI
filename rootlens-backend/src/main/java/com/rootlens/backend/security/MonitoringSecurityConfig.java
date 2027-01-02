package com.rootlens.backend.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class MonitoringSecurityConfig {

    @Value("${app.monitoring.username}")
    private String username;

    @Value("${app.monitoring.password}")
    private String password;

    @Bean
    @Order(1)
    public SecurityFilterChain monitoringSecurityFilterChain(
            HttpSecurity http,
            PasswordEncoder passwordEncoder) throws Exception {

        UserDetails prometheusUser = User
                .withUsername(username)
                .password(passwordEncoder.encode(password))
                .roles("MONITORING")
                .build();

        InMemoryUserDetailsManager userDetailsManager =
                new InMemoryUserDetailsManager(prometheusUser);

        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(userDetailsManager);

        provider.setPasswordEncoder(passwordEncoder);

        http
                .securityMatcher("/actuator/prometheus")

                .authenticationManager(
                        new ProviderManager(provider)
                )

                .authorizeHttpRequests(auth -> auth
                        .anyRequest()
                        .hasRole("MONITORING")
                )

                .httpBasic(Customizer.withDefaults())

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                );

        return http.build();
    }
}