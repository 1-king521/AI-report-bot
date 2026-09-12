package com.company.aireportbot.config;

import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class LlmConfigurationValidator {

    private final LlmProperties properties;

    LlmConfigurationValidator(LlmProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void validate() {
        if (!properties.isEnabled()) {
            return;
        }
        if (properties.getProtocol() == null) {
            throw new IllegalStateException("llm.protocol must be openai or anthropic");
        }
        requireText(properties.getBaseUrl(), "llm.base-url");
        requireText(properties.getApiKey(), "llm.api-key");
        requireText(properties.getModel(), "llm.model");
        if (properties.getMaxRetries() < 0) {
            throw new IllegalStateException("llm.max-retries must not be negative");
        }
        if (properties.getProtocol() == LlmProtocol.OPENAI
                && !"responses".equalsIgnoreCase(properties.getApiMode())
                && !"chat-completions".equalsIgnoreCase(properties.getApiMode())) {
            throw new IllegalStateException("llm.api-mode must be responses or chat-completions for OpenAI");
        }
        if (properties.getProtocol() == LlmProtocol.ANTHROPIC) {
            requireText(properties.getAnthropicVersion(), "llm.anthropic-version");
            if (properties.getMaxTokens() <= 0) {
                throw new IllegalStateException("llm.max-tokens must be greater than zero for Anthropic");
            }
        }
    }

    private void requireText(String value, String property) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(property + " must not be blank when llm.enabled=true");
        }
    }
}
