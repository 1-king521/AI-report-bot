package com.company.aireportbot.controller;

import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.entity.FilingRecord;

import java.time.LocalDateTime;

public record FilingResponse(
        Long id,
        String filingNo,
        String reporterId,
        String reporterName,
        Long departmentId,
        String departmentName,
        String aiTool,
        String purpose,
        LocalDateTime filingTime,
        NotifyStatus notifyStatus
) {
    public static FilingResponse from(FilingRecord record) {
        return new FilingResponse(
                record.getId(), record.getFilingNo(), record.getReporterId(), record.getReporterName(),
                record.getDepartmentId(), record.getDepartmentName(), record.getAiTool(), record.getPurpose(),
                record.getFilingTime(), record.getNotifyStatus());
    }
}
