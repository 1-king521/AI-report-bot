package com.company.aireportbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String adminApiKey = "";
    private String frontendUrl = "http://localhost:5173";
    private java.util.List<String> bootstrapCasdoorUserIds = new java.util.ArrayList<>();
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
    public String getFrontendUrl() { return frontendUrl; }
    public void setFrontendUrl(String value) { this.frontendUrl = value; }
    public java.util.List<String> getBootstrapCasdoorUserIds() { return bootstrapCasdoorUserIds; }
    public void setBootstrapCasdoorUserIds(java.util.List<String> value) { this.bootstrapCasdoorUserIds = value; }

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
