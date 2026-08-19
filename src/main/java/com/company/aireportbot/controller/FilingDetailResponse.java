package com.company.aireportbot.controller;

import com.company.aireportbot.entity.FilingRecord;
import com.company.aireportbot.entity.NotificationRecord;

import java.util.List;

public record FilingDetailResponse(FilingResponse filing, List<NotificationResponse> notifications) {
    public static FilingDetailResponse from(FilingRecord filing, List<NotificationRecord> notifications) {
        return new FilingDetailResponse(
                FilingResponse.from(filing),
                notifications.stream().map(NotificationResponse::from).toList());
    }
}
