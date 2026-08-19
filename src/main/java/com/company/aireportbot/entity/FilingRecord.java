package com.company.aireportbot.entity;

import com.company.aireportbot.domain.EmployeeProfile;
import com.company.aireportbot.domain.NotifyStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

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

    @Column(name = "dept_id")
    private Long departmentId;

    @Column(name = "dept_name")
    private String departmentName;

    @Column(name = "ai_tool", nullable = false)
    private String aiTool;

    @Column(nullable = false, length = 2000)
    private String purpose;

    @Column(name = "filing_time", nullable = false)
    private LocalDateTime filingTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "notify_status", nullable = false, length = 40)
    private NotifyStatus notifyStatus;

    protected FilingRecord() {
    }

    public FilingRecord(String filingNo, EmployeeProfile profile, String aiTool, String purpose) {
        this.filingNo = filingNo;
        this.reporterId = profile.userId();
        this.reporterName = profile.name();
        this.departmentId = profile.primaryDepartmentId();
        this.departmentName = profile.primaryDepartmentName();
        this.aiTool = aiTool;
        this.purpose = purpose;
        this.filingTime = LocalDateTime.now();
        this.notifyStatus = NotifyStatus.PENDING;
    }

    public void updateNotifyStatus(NotifyStatus notifyStatus) {
        this.notifyStatus = notifyStatus;
    }

    public Long getId() { return id; }
    public String getFilingNo() { return filingNo; }
    public String getReporterId() { return reporterId; }
    public String getReporterName() { return reporterName; }
    public Long getDepartmentId() { return departmentId; }
    public String getDepartmentName() { return departmentName; }
    public String getAiTool() { return aiTool; }
    public String getPurpose() { return purpose; }
    public LocalDateTime getFilingTime() { return filingTime; }
    public NotifyStatus getNotifyStatus() { return notifyStatus; }
}
