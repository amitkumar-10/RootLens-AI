package com.rootlens.backend.agent.config;

import com.rootlens.backend.agent.prompt.InvestigationSystemPrompt;

import org.springframework.ai.chat.client.ChatClient;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiAgentConfig {

    @Bean
    public ChatClient investigationChatClient(
            ChatClient.Builder builder) {

        return builder
                .defaultSystem(
                        InvestigationSystemPrompt.SYSTEM_PROMPT
                )
                .build();
    }
}