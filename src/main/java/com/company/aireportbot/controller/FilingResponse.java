package com.company.aireportbot.controller;

import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.domain.OaStatus;
import com.company.aireportbot.domain.RiskLevel;
import com.company.aireportbot.domain.DepartmentSummary;
import com.company.aireportbot.entity.FilingRecord;

import java.time.LocalDateTime;
import java.util.List;
import com.company.aireportbot.domain.UserSummary;

public record FilingResponse(
        Long id,
        String filingNo,
        String reporterId,
        String reporterName,
        Long departmentId,
        String departmentName,
        List<DepartmentSummary> departments,
        List<UserSummary> ccRecipients,
        String aiTool,
        String purpose,
        String usageScenario,
        boolean riskQ1,
        boolean riskQ2,
        boolean riskQ3,
        boolean riskQ4,
        boolean riskQ5,
        int riskSignalCount,
        RiskLevel riskLevel,
        String riskRuleVersion,
        OaStatus oaStatus,
        String oaProcessInstanceId,
        String oaErrorMessage,
        LocalDateTime filingTime,
        NotifyStatus notifyStatus
) {
    public static FilingResponse from(FilingRecord record) {
        return new FilingResponse(
                record.getId(), record.getFilingNo(), record.getReporterId(), record.getReporterName(),
                record.getDepartmentId(), record.getDepartmentName(), record.getDepartments(), record.getCcRecipients(),
                record.getAiTool(), record.getPurpose(),
                record.getUsageScenario(),
                record.isRiskQ1(), record.isRiskQ2(), record.isRiskQ3(), record.isRiskQ4(), record.isRiskQ5(),
                record.getRiskSignalCount(), record.getRiskLevel(), record.getRiskRuleVersion(), record.getOaStatus(),
                record.getOaProcessInstanceId(), record.getOaErrorMessage(),
                record.getFilingTime(), record.getNotifyStatus());
    }
}
