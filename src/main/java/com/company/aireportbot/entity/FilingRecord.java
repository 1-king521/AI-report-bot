package com.company.aireportbot.entity;

import com.company.aireportbot.domain.DepartmentSummary;
import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.NotifyStatus;
import com.company.aireportbot.domain.OaStartResult;
import com.company.aireportbot.domain.OaStatus;
import com.company.aireportbot.domain.RiskLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.company.aireportbot.domain.UserSummary;

@Entity
@Table(name = "filing_record")
public class FilingRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "filing_no", nullable = false, unique = true, length = 64)
    private String filingNo;

    @Column(name = "reporter_id", nullable = false, length = 128)
    private String reporterId;

    @Column(name = "reporter_name", nullable = false)
    private String reporterName;

    @Convert(converter = DepartmentListConverter.class)
    @Column(name = "departments_json", nullable = false, length = 10000)
    private List<DepartmentSummary> departments = List.of();

    @Column(name = "cc_user_ids", length = 2000)
    private String ccUserIds;

    @Column(name = "cc_user_names", length = 2000)
    private String ccUserNames;

    @Column(name = "ai_tool", nullable = false)
    private String aiTool;

    @Column(nullable = false, length = 2000)
    private String purpose;

    @Column(name = "usage_scenario", length = 1000)
    private String usageScenario;

    @Column(name = "risk_q1", nullable = false)
    private boolean riskQ1;

    @Column(name = "risk_q2", nullable = false)
    private boolean riskQ2;

    @Column(name = "risk_q3", nullable = false)
    private boolean riskQ3;

    @Column(name = "risk_q4", nullable = false)
    private boolean riskQ4;

    @Column(name = "risk_q5", nullable = false)
    private boolean riskQ5;

    @Column(name = "risk_signal_count", nullable = false)
    private int riskSignalCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, length = 20)
    private RiskLevel riskLevel;

    @Column(name = "risk_rule_version", nullable = false, length = 20)
    private String riskRuleVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "oa_status", nullable = false, length = 30)
    private OaStatus oaStatus;

    @Column(name = "oa_process_instance_id", length = 128)
    private String oaProcessInstanceId;

    @Column(name = "oa_error_message", length = 1000)
    private String oaErrorMessage;

    @Column(name = "filing_time", nullable = false)
    private LocalDateTime filingTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "notify_status", nullable = false, length = 40)
    private NotifyStatus notifyStatus;

    protected FilingRecord() {
    }

    public FilingRecord(String filingNo, EmployeeProfile profile, String aiTool, String purpose, String usageScenario,
                        boolean riskQ1, boolean riskQ2, boolean riskQ3, boolean riskQ4, boolean riskQ5) {
        this.filingNo = filingNo;
        this.reporterId = profile.userId();
        this.reporterName = profile.name();
        this.departments = profile.departments();
        this.aiTool = aiTool;
        this.purpose = purpose;
        this.usageScenario = usageScenario;
        this.riskQ1 = riskQ1;
        this.riskQ2 = riskQ2;
        this.riskQ3 = riskQ3;
        this.riskQ4 = riskQ4;
        this.riskQ5 = riskQ5;
        this.riskSignalCount = (riskQ1 ? 1 : 0) + (riskQ2 ? 1 : 0) + (riskQ3 ? 1 : 0)
                + (riskQ4 ? 1 : 0) + (riskQ5 ? 1 : 0);
        this.riskLevel = riskSignalCount >= 4 ? RiskLevel.HIGH : RiskLevel.GENERAL;
        this.riskRuleVersion = "V1";
        this.oaStatus = riskLevel == RiskLevel.HIGH ? OaStatus.NOT_CONFIGURED : OaStatus.NOT_REQUIRED;
        this.filingTime = LocalDateTime.now();
        this.notifyStatus = NotifyStatus.PENDING;
    }

    public FilingRecord(String filingNo, EmployeeProfile profile, String aiTool, String purpose, String usageScenario) {
        this(filingNo, profile, aiTool, purpose, usageScenario, false, false, false, false, false);
    }

    public void setCcRecipients(List<UserSummary> recipients) {
        Map<String, String> unique = new LinkedHashMap<>();
        if (recipients != null) recipients.forEach(recipient -> {
            if (recipient != null && recipient.userId() != null && !recipient.userId().isBlank()) {
                unique.putIfAbsent(recipient.userId(), recipient.name() == null ? recipient.userId() : recipient.name());
            }
        });
        ccUserIds = String.join(",", unique.keySet());
        ccUserNames = String.join(",", unique.values());
    }

    public List<UserSummary> getCcRecipients() {
        List<UserSummary> result = new ArrayList<>();
        String[] ids = ccUserIds == null ? new String[0] : ccUserIds.split(",", -1);
        String[] names = ccUserNames == null ? new String[0] : ccUserNames.split(",", -1);
        for (int i = 0; i < ids.length; i++) {
            if (!ids[i].isBlank()) result.add(new UserSummary(ids[i], i < names.length ? names[i] : ids[i]));
        }
        return result;
    }

    public void updateNotifyStatus(NotifyStatus notifyStatus) {
        this.notifyStatus = notifyStatus;
    }

    public void applyOaResult(OaStartResult result) {
        if (result.success()) {
            oaStatus = OaStatus.PENDING;
            oaProcessInstanceId = result.processInstanceId();
            oaErrorMessage = null;
        } else {
            oaStatus = result.configured() ? OaStatus.CREATE_FAILED : OaStatus.NOT_CONFIGURED;
            oaErrorMessage = result.errorMessage();
        }
    }

    public void markOaWaitingUser() { oaStatus = OaStatus.WAITING_USER; oaErrorMessage = null; }
    public void markOaSubmitted(String processInstanceId) {
        oaStatus = OaStatus.SUBMITTED;
        if (processInstanceId != null && !processInstanceId.isBlank()) oaProcessInstanceId = processInstanceId;
        oaErrorMessage = null;
    }

    public Long getId() { return id; }
    public String getFilingNo() { return filingNo; }
    public String getReporterId() { return reporterId; }
    public String getReporterName() { return reporterName; }
    public Long getDepartmentId() {
        return departments.isEmpty() ? null : departments.getFirst().id();
    }
    public String getDepartmentName() {
        return departments.isEmpty() ? null : departments.getFirst().name();
    }
    public List<DepartmentSummary> getDepartments() { return departments; }
    public String getAiTool() { return aiTool; }
    public String getPurpose() { return purpose; }
    public String getUsageScenario() { return usageScenario; }
    public boolean isRiskQ1() { return riskQ1; }
    public boolean isRiskQ2() { return riskQ2; }
    public boolean isRiskQ3() { return riskQ3; }
    public boolean isRiskQ4() { return riskQ4; }
    public boolean isRiskQ5() { return riskQ5; }
    public int getRiskSignalCount() { return riskSignalCount; }
    public RiskLevel getRiskLevel() { return riskLevel; }
    public String getRiskRuleVersion() { return riskRuleVersion; }
    public OaStatus getOaStatus() { return oaStatus; }
    public String getOaProcessInstanceId() { return oaProcessInstanceId; }
    public String getOaErrorMessage() { return oaErrorMessage; }
    public LocalDateTime getFilingTime() { return filingTime; }
    public NotifyStatus getNotifyStatus() { return notifyStatus; }
}
