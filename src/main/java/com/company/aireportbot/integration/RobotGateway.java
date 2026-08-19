package com.company.aireportbot.integration;

import com.company.aireportbot.domain.SendResult;

public interface RobotGateway {
    void replyToSession(String sessionWebhook, String content);
    SendResult sendSingleChat(String userId, String content);
}

