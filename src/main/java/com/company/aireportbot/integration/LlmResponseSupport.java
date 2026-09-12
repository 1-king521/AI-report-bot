package com.company.aireportbot.integration;

import org.springframework.util.StringUtils;

final class LlmResponseSupport {

    private LlmResponseSupport() {
    }

    static String preview(String value) {
        if (!StringUtils.hasText(value)) {
            return "<empty>";
        }
        String normalized = value.replaceAll("\\s+", " ");
        return normalized.length() <= 500 ? normalized : normalized.substring(0, 500) + "...";
    }
}
