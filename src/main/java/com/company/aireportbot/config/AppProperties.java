package com.company.aireportbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String adminApiKey = "";
    private List<String> corsAllowedOrigins = new ArrayList<>(List.of(
            "http://localhost:5173",
            "http://192.168.13.71:5173"
    ));
    private long conversationTimeoutMs = 1800000L;
    private long conversationTimeoutCleanupDelayMs = 60000L;

    public String getAdminApiKey() {
        return adminApiKey;
    }

    public void setAdminApiKey(String adminApiKey) {
        this.adminApiKey = adminApiKey;
    }

    public List<String> getCorsAllowedOrigins() {
        return corsAllowedOrigins;
    }

    public void setCorsAllowedOrigins(List<String> corsAllowedOrigins) {
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    public long getConversationTimeoutMs() { return conversationTimeoutMs; }
    public void setConversationTimeoutMs(long value) { this.conversationTimeoutMs = value; }
    public long getConversationTimeoutCleanupDelayMs() { return conversationTimeoutCleanupDelayMs; }
    public void setConversationTimeoutCleanupDelayMs(long value) { this.conversationTimeoutCleanupDelayMs = value; }
}
