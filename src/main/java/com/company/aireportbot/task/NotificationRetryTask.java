package com.company.aireportbot.task;

import com.company.aireportbot.service.FilingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationRetryTask {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetryTask.class);
    private final FilingService filingService;

    public NotificationRetryTask(FilingService filingService) {
        this.filingService = filingService;
    }

    @Scheduled(fixedDelayString = "${app.notification-retry-delay-ms:300000}")
    public void retryFailedNotifications() {
        try {
            filingService.retryFailedNotifications(3);
        } catch (RuntimeException exception) {
            log.error("Failed to run notification retry task", exception);
        }
    }
}
