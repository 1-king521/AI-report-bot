package com.company.aireportbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "processed_message")
public class ProcessedMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_id", nullable = false, unique = true, length = 255)
    private String messageId;

    @Column(name = "user_id", nullable = false, length = 128)
    private String userId;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    protected ProcessedMessage() {
    }

    private ProcessedMessage(String messageId, String userId) {
        this.messageId = messageId;
        this.userId = userId;
        this.receivedAt = LocalDateTime.now();
    }

    public static ProcessedMessage of(String messageId, String userId) {
        return new ProcessedMessage(messageId, userId);
    }
}
