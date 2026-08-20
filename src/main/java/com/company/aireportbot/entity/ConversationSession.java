package com.company.aireportbot.entity;

import com.company.aireportbot.domain.ConversationState;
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
@Table(name = "conversation_session")
public class ConversationSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true, length = 128)
    private String userId;

    @Column(name = "conversation_id")
    private String conversationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ConversationState state;

    @Column(name = "ai_tool")
    private String aiTool;

    @Column(length = 2000)
    private String purpose;

    @Column(name = "draft_id", nullable = false, unique = true, length = 64)
    private String draftId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ConversationSession() {
    }

    public static ConversationSession start(String userId, String conversationId, String draftId) {
        ConversationSession session = new ConversationSession();
        session.userId = userId;
        session.conversationId = conversationId;
        session.draftId = draftId;
        session.state = ConversationState.WAITING_DETAILS;
        session.createdAt = LocalDateTime.now();
        session.updatedAt = session.createdAt;
        return session;
    }

    public void mergeDetails(String aiTool, String purpose) {
        if (aiTool != null && !aiTool.isBlank()) {
            this.aiTool = aiTool.trim();
        }
        if (purpose != null && !purpose.isBlank()) {
            this.purpose = purpose.trim();
        }
        this.state = this.aiTool == null
                ? ConversationState.WAITING_AI_TOOL
                : this.purpose == null ? ConversationState.WAITING_PURPOSE : ConversationState.WAITING_CONFIRMATION;
        touch();
    }

    public boolean isComplete() {
        return aiTool != null && !aiTool.isBlank() && purpose != null && !purpose.isBlank();
    }

    public void captureAiTool(String aiTool) {
        this.aiTool = aiTool;
        this.state = ConversationState.WAITING_PURPOSE;
        touch();
    }

    public void capturePurpose(String purpose) {
        this.purpose = purpose;
        this.state = ConversationState.WAITING_CONFIRMATION;
        touch();
    }

    public void restart() {
        this.aiTool = null;
        this.purpose = null;
        this.state = ConversationState.WAITING_DETAILS;
        touch();
    }

    private void touch() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getUserId() { return userId; }
    public String getConversationId() { return conversationId; }
    public ConversationState getState() { return state; }
    public String getAiTool() { return aiTool; }
    public String getPurpose() { return purpose; }
    public String getDraftId() { return draftId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
