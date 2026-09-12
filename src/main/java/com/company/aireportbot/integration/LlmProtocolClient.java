package com.company.aireportbot.integration;

import com.company.aireportbot.config.LlmProtocol;

import java.util.Optional;

public interface LlmProtocolClient {

    LlmProtocol protocol();

    Optional<String> generate(String systemPrompt, String userPrompt);
}
