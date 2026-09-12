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
    private String oaFormUrl = "";
    private String oaAttachmentFieldName = "附件上传（如有）";
    private List<String> fallbackSupervisorUserIds = new ArrayList<>();
    private int maxDepartmentDepth = 20;
    private long organizationRootDepartmentId = 1L;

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

    public String getOaFormUrl() { return oaFormUrl; }
    public void setOaFormUrl(String oaFormUrl) { this.oaFormUrl = oaFormUrl; }

    public String getOaAttachmentFieldName() { return oaAttachmentFieldName; }
    public void setOaAttachmentFieldName(String oaAttachmentFieldName) { this.oaAttachmentFieldName = oaAttachmentFieldName; }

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

    public long getOrganizationRootDepartmentId() { return organizationRootDepartmentId; }
    public void setOrganizationRootDepartmentId(long value) { this.organizationRootDepartmentId = value; }
}
