package com.company.aireportbot.controller;

import com.company.aireportbot.domain.NotificationStatus;
import com.company.aireportbot.entity.NotificationRecord;

import java.time.LocalDateTime;

public record NotificationResponse(
        Long id,
        String receiverId,
        String receiverName,
        NotificationStatus status,
        String errorMessage,
        int retryCount,
        LocalDateTime sentTime,
        LocalDateTime createdAt
) {
    public static NotificationResponse from(NotificationRecord record) {
        return new NotificationResponse(
                record.getId(), record.getReceiverId(), record.getReceiverName(), record.getStatus(),
                record.getErrorMessage(), record.getRetryCount(), record.getSentTime(), record.getCreatedAt());
    }
}
