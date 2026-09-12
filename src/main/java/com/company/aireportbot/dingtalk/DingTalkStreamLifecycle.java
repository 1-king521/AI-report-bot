package com.company.aireportbot.dingtalk;

import com.alibaba.fastjson2.JSONObject;
import com.company.aireportbot.config.DingTalkProperties;
import com.company.aireportbot.service.ConversationService;
import com.company.aireportbot.domain.IncomingFile;
import com.company.aireportbot.domain.IncomingMessage;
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

import java.util.List;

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
            // Temporary diagnostics: this includes sessionWebhook and other sensitive fields.
            //log.info("Received DingTalk callback JSON (complete):\n{}",
                    //request.toJSONString(JSONWriter.Feature.PrettyFormat));
            String userId = request.getString("senderStaffId");
            String conversationId = request.getString("conversationId");
            JSONObject text = request.getJSONObject("text");
            String content = text == null ? null : text.getString("content");
            IncomingFile file = parseFile(request);

            log.info("Received DingTalk bot message: msgtype={}, senderStaffId={}, conversationId={}, "
                            + "content={}, hasFile={}",
                    request.getString("msgtype"), userId, conversationId, content, file != null);

            String sessionWebhook = request.getString("sessionWebhook");
            if (!StringUtils.hasText(userId)
                    || (!StringUtils.hasText(content) && file == null)) {
                log.warn("Ignored DingTalk message without senderStaffId, text, or file: "
                                + "msgtype={}, senderStaffId={}, conversationId={}",
                        request.getString("msgtype"), userId, conversationId);
                return new JSONObject();
            }
            try {
                conversationService.handleIncoming(userId, conversationId, sessionWebhook,
                        new IncomingMessage(content, List.of(), file));
            } catch (RuntimeException ex) {
                log.error("Failed to handle DingTalk message from {}", userId, ex);
            }
            return new JSONObject();
        }

        private IncomingFile parseFile(JSONObject request) {
            if (!"file".equalsIgnoreCase(request.getString("msgtype"))) return null;
            Object rawContent = request.get("content");
            JSONObject source = rawContent instanceof JSONObject value ? value : null;
            if (source == null) {
                Object rawFile = request.get("file");
                source = rawFile instanceof JSONObject value ? value : null;
            }
            if (source == null) return null;
            String fileName = source.getString("fileName");
            if (!StringUtils.hasText(fileName)) fileName = source.getString("filename");
            String downloadCode = source.getString("downloadCode");
            String mediaId = source.getString("mediaId");
            if (!StringUtils.hasText(fileName) && !StringUtils.hasText(downloadCode) && !StringUtils.hasText(mediaId)) return null;
            return new IncomingFile(StringUtils.hasText(fileName) ? fileName : "未命名附件", downloadCode, mediaId,
                    source.getString("fileType"), source.getLong("fileSize"));
        }
    }
}
