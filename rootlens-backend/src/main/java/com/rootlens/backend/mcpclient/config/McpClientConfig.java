package com.rootlens.backend.mcpclient.config;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;

import org.springframework.ai.mcp.customizer.McpClientCustomizer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;

@Configuration
public class McpClientConfig {

    @Bean
    public McpClientCustomizer<HttpClientStreamableHttpTransport.Builder>
    rootlensTransportCustomizer(
            @Value("${app.mcp.service-token}") String serviceToken) {

        if (serviceToken == null ||
                serviceToken.isBlank() ||
                serviceToken.length() < 32) {

            throw new IllegalStateException(
                    "Invalid MCP service token"
            );
        }

        return (name, builder) -> {

            // Only attach credentials to RootLens MCP server
            if (!"rootlens".equals(name)) {
                return;
            }

            builder.clientBuilder(
                    HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(5))
                            .followRedirects(HttpClient.Redirect.NEVER)
            );

            builder.requestBuilder(
                    HttpRequest.newBuilder()
                            .setHeader(
                                    "Authorization",
                                    "Bearer " + serviceToken
                            )
            );
        };
    }
}