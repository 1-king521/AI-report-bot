package com.company.aireportbot.task;

import com.company.aireportbot.config.AppProperties;
import com.company.aireportbot.repository.ConversationSessionRepository;
import com.company.aireportbot.domain.SendResult;
import com.company.aireportbot.integration.RobotGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

@Component
public class ConversationSessionCleanupTask {
    private static final Logger log = LoggerFactory.getLogger(ConversationSessionCleanupTask.class);
    private final ConversationSessionRepository sessionRepository;
    private final AppProperties appProperties;
    private final RobotGateway robotGateway;

    public ConversationSessionCleanupTask(ConversationSessionRepository sessionRepository, AppProperties appProperties,
                                           RobotGateway robotGateway) {
        this.sessionRepository = sessionRepository;
        this.appProperties = appProperties;
        this.robotGateway = robotGateway;
    }

    @Scheduled(fixedDelayString = "${app.conversation-timeout-cleanup-delay-ms:60000}")
    @Transactional
    public void deleteExpiredSessions() {
        long timeoutMs = appProperties.getConversationTimeoutMs();
        if (timeoutMs <= 0) return;
        LocalDateTime now = LocalDateTime.now();
        var candidates = sessionRepository.findByUpdatedAtBefore(
                now.minus(Duration.ofMillis(timeoutMs)));
        int deleted = 0;
        for (var session : candidates) {
            try {
                SendResult result = robotGateway.sendSingleChat(session.getUserId(),
                        "本次报备会话因长时间未操作已过期，未生成报备记录。\n如需继续报备，请重新发送报备内容。\n");
                if (result.success()) {
                    sessionRepository.delete(session);
                    deleted++;
                } else {
                    log.warn("Unable to send expiration notice to user {}: {}",
                            session.getUserId(), result.errorMessage());
                }
            } catch (RuntimeException exception) {
                log.warn("Unable to send expiration notice to user {}", session.getUserId(), exception);
            }
        }
        if (deleted > 0) {
            log.info("Sent expiration notices and deleted {} conversation sessions", deleted);
        }
    }
}
