package com.company.aireportbot.integration;

import com.company.aireportbot.config.DingTalkProperties;
import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.SendResult;
import com.company.aireportbot.domain.UserSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(prefix = "dingtalk", name = "enabled", havingValue = "false", matchIfMissing = true)
public class LocalDingTalkAdapter implements OrganizationDirectory, RobotGateway {

    private static final Logger log = LoggerFactory.getLogger(LocalDingTalkAdapter.class);
    private final DingTalkProperties properties;

    public LocalDingTalkAdapter(DingTalkProperties properties) {
        this.properties = properties;
    }

    @Override
    public EmployeeProfile resolveEmployee(String userId) {
        return new EmployeeProfile(userId, "本地用户-" + userId, 1L, "本地测试部门");
    }

    @Override
    public List<UserSummary> resolveSupervisors(EmployeeProfile employee) {
        return properties.getFallbackSupervisorUserIds().stream()
                .filter(id -> id != null && !id.isBlank() && !id.equals(employee.userId()))
                .map(id -> new UserSummary(id, "本地主管-" + id))
                .toList();
    }

    @Override
    public void replyToSession(String sessionWebhook, String content) {
        log.info("Local reply [{}]: {}", sessionWebhook, content);
    }

    @Override
    public SendResult sendSingleChat(String userId, String content) {
        log.info("Local single chat [{}]: {}", userId, content);
        return SendResult.ok();
    }
}

