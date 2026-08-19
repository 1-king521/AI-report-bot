package com.company.aireportbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "dingtalk")
public class DingTalkProperties {

    private boolean enabled;
    private String clientId = "";
    private String clientSecret = "";
    private String robotCode = "";
    private List<String> fallbackSupervisorUserIds = new ArrayList<>();
    private int maxDepartmentDepth = 20;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getClientSecret() {
        return clientSecret;
    }

    public void setClientSecret(String clientSecret) {
        this.clientSecret = clientSecret;
    }

    public String getRobotCode() {
        return robotCode;
    }

    public void setRobotCode(String robotCode) {
        this.robotCode = robotCode;
    }

    public List<String> getFallbackSupervisorUserIds() {
        return fallbackSupervisorUserIds;
    }

    public void setFallbackSupervisorUserIds(List<String> fallbackSupervisorUserIds) {
        this.fallbackSupervisorUserIds = fallbackSupervisorUserIds;
    }

    public int getMaxDepartmentDepth() {
        return maxDepartmentDepth;
    }

    public void setMaxDepartmentDepth(int maxDepartmentDepth) {
        this.maxDepartmentDepth = maxDepartmentDepth;
    }
}

