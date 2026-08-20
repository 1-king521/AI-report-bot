package com.company.aireportbot.integration;

import com.company.aireportbot.domain.AiUsageExtraction;

import java.util.Optional;

public interface AiUsageInterpreter {
    Optional<AiUsageExtraction> interpret(String message, String knownAiTool, String knownPurpose);
}
