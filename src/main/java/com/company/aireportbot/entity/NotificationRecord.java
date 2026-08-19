package com.company.aireportbot.entity;

import com.company.aireportbot.domain.NotificationStatus;
import com.company.aireportbot.domain.SendResult;
import com.company.aireportbot.domain.UserSummary;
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
@Table(name = "notification_record")
public class NotificationRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "filing_id", nullable = false)
    private Long filingId;

    @Column(name = "receiver_id", nullable = false, length = 128)
    private String receiverId;

    @Column(name = "receiver_name", nullable = false)
    private String receiverName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationStatus status;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "sent_time")
    private LocalDateTime sentTime;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected NotificationRecord() {
    }

    public NotificationRecord(Long filingId, UserSummary receiver) {
        this.filingId = filingId;
        this.receiverId = receiver.userId();
        this.receiverName = receiver.name();
        this.status = NotificationStatus.PENDING;
        this.retryCount = 0;
        this.createdAt = LocalDateTime.now();
    }

    public void applyResult(SendResult result) {
        if (result.success()) {
            this.status = NotificationStatus.SUCCESS;
            this.errorMessage = null;
            this.sentTime = LocalDateTime.now();
        } else {
            this.status = NotificationStatus.FAILED;
            this.errorMessage = result.errorMessage();
            this.retryCount++;
        }
    }

    public Long getId() { return id; }
    public Long getFilingId() { return filingId; }
    public String getReceiverId() { return receiverId; }
    public String getReceiverName() { return receiverName; }
    public NotificationStatus getStatus() { return status; }
    public String getErrorMessage() { return errorMessage; }
    public int getRetryCount() { return retryCount; }
    public LocalDateTime getSentTime() { return sentTime; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}

