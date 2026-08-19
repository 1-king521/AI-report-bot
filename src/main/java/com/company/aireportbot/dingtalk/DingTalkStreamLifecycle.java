package com.company.aireportbot.dingtalk;

import com.alibaba.fastjson2.JSONObject;
import com.company.aireportbot.config.DingTalkProperties;
import com.company.aireportbot.service.ConversationService;
import com.dingtalk.open.app.api.OpenDingTalkClient;
import com.dingtalk.open.app.api.OpenDingTalkStreamClientBuilder;
import com.dingtalk.open.app.api.callback.OpenDingTalkCallbackListener;
import com.dingtalk.open.app.api.security.AuthClientCredential;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@ConditionalOnProperty(prefix = "dingtalk", name = "enabled", havingValue = "true")
public class DingTalkStreamLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(DingTalkStreamLifecycle.class);
    private static final String ROBOT_TOPIC = "/v1.0/im/bot/messages/get";

    private final DingTalkProperties properties;
    private final ConversationService conversationService;
    private volatile boolean running;
    private OpenDingTalkClient client;

    public DingTalkStreamLifecycle(DingTalkProperties properties, ConversationService conversationService) {
        this.properties = properties;
        this.conversationService = conversationService;
    }

    @Override
    public synchronized void start() {
        if (running) return;
        if (!StringUtils.hasText(properties.getClientId()) || !StringUtils.hasText(properties.getClientSecret())) {
            throw new IllegalStateException("DINGTALK_CLIENT_ID and DINGTALK_CLIENT_SECRET are required");
        }
        try {
            client = OpenDingTalkStreamClientBuilder.custom()
                    .credential(new AuthClientCredential(properties.getClientId(), properties.getClientSecret()))
                    .registerCallbackListener(ROBOT_TOPIC, new RobotMessageListener())
                    .build();
            client.start();
            running = true;
            log.info("DingTalk Stream client started, topic={}", ROBOT_TOPIC);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to start DingTalk Stream client", ex);
        }
    }

    @Override
    public synchronized void stop() {
        if (client != null) {
            try {
                client.stop();
            } catch (Exception ex) {
                log.warn("Unable to stop DingTalk Stream client cleanly", ex);
            }
        }
        running = false;
        log.info("DingTalk Stream client stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    private class RobotMessageListener implements OpenDingTalkCallbackListener<JSONObject, JSONObject> {
        @Override
        public JSONObject execute(JSONObject request) {
            String userId = request.getString("senderStaffId");
            String conversationId = request.getString("conversationId");
            String sessionWebhook = request.getString("sessionWebhook");
            JSONObject text = request.getJSONObject("text");
            String content = text == null ? null : text.getString("content");
            if (!StringUtils.hasText(userId) || !StringUtils.hasText(content)) {
                log.warn("Ignored DingTalk message without senderStaffId or text: {}", request.toJSONString());
                return new JSONObject();
            }
            try {
                conversationService.handleIncoming(userId, conversationId, sessionWebhook, content);
            } catch (RuntimeException ex) {
                log.error("Failed to handle DingTalk message from {}", userId, ex);
            }
            return new JSONObject();
        }
    }
}
