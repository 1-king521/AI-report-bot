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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.company.aireportbot.domain.PersonMention;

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

    @Column(name = "usage_scenario", length = 1000)
    private String usageScenario;

    @Column(name = "cc_user_ids", length = 2000)
    private String ccUserIds;

    @Column(name = "cc_user_names", length = 2000)
    private String ccUserNames;

    @Column(name = "risk_q1")
    private Boolean riskQ1;

    @Column(name = "risk_q2")
    private Boolean riskQ2;

    @Column(name = "risk_q3")
    private Boolean riskQ3;

    @Column(name = "risk_q4")
    private Boolean riskQ4;

    @Column(name = "risk_q5")
    private Boolean riskQ5;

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

    public void mergeDetails(String aiTool, String purpose, String usageScenario) {
        if (aiTool != null && !aiTool.isBlank()) {
            this.aiTool = aiTool.trim();
        }
        if (purpose != null && !purpose.isBlank()) {
            this.purpose = purpose.trim();
        }
        if (usageScenario != null && !usageScenario.isBlank()) {
            this.usageScenario = usageScenario.trim();
        }
        this.state = this.aiTool == null
                ? ConversationState.WAITING_AI_TOOL
                : this.purpose == null ? ConversationState.WAITING_PURPOSE
                : this.usageScenario == null ? ConversationState.WAITING_USAGE_SCENARIO
                : ConversationState.WAITING_CONFIRMATION;
        touch();
    }

    public void addMentions(List<PersonMention> mentions) {
        if (mentions == null || mentions.isEmpty()) return;
        Map<String, String> recipients = new LinkedHashMap<>();
        String[] ids = ccUserIds == null ? new String[0] : ccUserIds.split(",", -1);
        String[] names = ccUserNames == null ? new String[0] : ccUserNames.split(",", -1);
        for (int i = 0; i < ids.length; i++) {
            if (!ids[i].isBlank()) recipients.put(ids[i], i < names.length ? names[i] : ids[i]);
        }
        mentions.forEach(mention -> {
            if (mention != null && mention.userId() != null && !mention.userId().isBlank()) {
                recipients.putIfAbsent(mention.userId(), mention.name() == null || mention.name().isBlank()
                        ? mention.userId() : mention.name());
            }
        });
        ccUserIds = String.join(",", recipients.keySet());
        ccUserNames = String.join(",", recipients.values());
        touch();
    }

    public List<com.company.aireportbot.domain.UserSummary> getCcRecipients() {
        List<com.company.aireportbot.domain.UserSummary> result = new ArrayList<>();
        String[] ids = ccUserIds == null ? new String[0] : ccUserIds.split(",", -1);
        String[] names = ccUserNames == null ? new String[0] : ccUserNames.split(",", -1);
        for (int i = 0; i < ids.length; i++) {
            if (!ids[i].isBlank()) result.add(new com.company.aireportbot.domain.UserSummary(ids[i], i < names.length ? names[i] : ids[i]));
        }
        return result;
    }

    public boolean isComplete() {
        return aiTool != null && !aiTool.isBlank()
                && purpose != null && !purpose.isBlank()
                && usageScenario != null && !usageScenario.isBlank();
    }

    public void captureAiTool(String aiTool) {
        this.aiTool = aiTool;
        this.state = ConversationState.WAITING_PURPOSE;
        touch();
    }

    public void capturePurpose(String purpose) {
        this.purpose = purpose;
        this.state = ConversationState.WAITING_USAGE_SCENARIO;
        touch();
    }

    public void restart() {
        this.aiTool = null;
        this.purpose = null;
        this.usageScenario = null;
        this.ccUserIds = null;
        this.ccUserNames = null;
        clearRiskAnswers();
        this.state = ConversationState.WAITING_DETAILS;
        touch();
    }

    public void startRiskAssessment() {
        clearRiskAnswers();
        this.state = ConversationState.WAITING_RISK_ANSWERS;
        touch();
    }

    public void answerRiskAssessment(boolean riskQ1, boolean riskQ2, boolean riskQ3,
                                     boolean riskQ4, boolean riskQ5) {
        if (state != ConversationState.WAITING_RISK_ANSWERS
                && state != ConversationState.WAITING_RISK_Q1
                && state != ConversationState.WAITING_RISK_Q2
                && state != ConversationState.WAITING_RISK_Q3
                && state != ConversationState.WAITING_RISK_Q4
                && state != ConversationState.WAITING_RISK_Q5) {
            throw new IllegalStateException("Session is not waiting for risk answers");
        }
        this.riskQ1 = riskQ1;
        this.riskQ2 = riskQ2;
        this.riskQ3 = riskQ3;
        this.riskQ4 = riskQ4;
        this.riskQ5 = riskQ5;
        this.state = ConversationState.WAITING_RISK_CONFIRMATION;
        touch();
    }

    public void startOaAttachments() { this.state = ConversationState.WAITING_OA_ATTACHMENTS; touch(); }
    public void startOaConfirmation() { this.state = ConversationState.WAITING_OA_CONFIRMATION; touch(); }
    public void waitForNextFiling() { this.state = ConversationState.WAITING_NEXT_FILING; touch(); }

    public void startNextFiling() {
        restart();
    }

    public int riskSignalCount() {
        int count = 0;
        if (Boolean.TRUE.equals(riskQ1)) count++;
        if (Boolean.TRUE.equals(riskQ2)) count++;
        if (Boolean.TRUE.equals(riskQ3)) count++;
        if (Boolean.TRUE.equals(riskQ4)) count++;
        if (Boolean.TRUE.equals(riskQ5)) count++;
        return count;
    }

    private void clearRiskAnswers() {
        riskQ1 = null;
        riskQ2 = null;
        riskQ3 = null;
        riskQ4 = null;
        riskQ5 = null;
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
    public String getUsageScenario() { return usageScenario; }
    public Boolean getRiskQ1() { return riskQ1; }
    public Boolean getRiskQ2() { return riskQ2; }
    public Boolean getRiskQ3() { return riskQ3; }
    public Boolean getRiskQ4() { return riskQ4; }
    public Boolean getRiskQ5() { return riskQ5; }
    public String getDraftId() { return draftId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
