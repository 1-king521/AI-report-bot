package com.company.aireportbot.domain;

import org.springframework.util.StringUtils;

public record AiUsageExtraction(
        boolean reportableContent,
        String aiTool,
        String purpose,
        String usageScenario,
        double confidence
) {
    public AiUsageExtraction(boolean reportableContent, String aiTool, String purpose, double confidence) {
        this(reportableContent, aiTool, purpose, null, confidence);
    }
    public AiUsageExtraction {
        aiTool = normalize(aiTool, 255);
        purpose = normalize(purpose, 2000);
        usageScenario = normalize(usageScenario, 1000);
        confidence = Math.max(0, Math.min(1, confidence));
    }

    public boolean hasAiTool() {
        return StringUtils.hasText(aiTool);
    }

    public boolean hasPurpose() {
        return StringUtils.hasText(purpose);
    }

    public boolean hasUsageScenario() {
        return StringUtils.hasText(usageScenario);
    }

    private static String normalize(String value, int maxLength) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String normalized = value.trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }
}
