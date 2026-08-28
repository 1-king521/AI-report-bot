package com.company.aireportbot.integration;

import com.company.aireportbot.domain.AiUsageExtraction;

import java.util.Optional;

public interface AiUsageInterpreter {
    default Optional<AiUsageExtraction> interpret(String message, String knownAiTool, String knownPurpose) {
        return interpret(message, knownAiTool, knownPurpose, null);
    }

    Optional<AiUsageExtraction> interpret(String message, String knownAiTool, String knownPurpose,
                                          String knownUsageScenario);
}
