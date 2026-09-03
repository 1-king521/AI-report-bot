package com.company.aireportbot.domain;

public enum ConversationState {
    WAITING_DETAILS,
    WAITING_AI_TOOL,
    WAITING_PURPOSE,
    WAITING_USAGE_SCENARIO,
    WAITING_CONFIRMATION,
    WAITING_RISK_ANSWERS,
    // Retained so sessions created by an older deployment can still be loaded.
    WAITING_RISK_Q1,
    WAITING_RISK_Q2,
    WAITING_RISK_Q3,
    WAITING_RISK_Q4,
    WAITING_RISK_Q5,
    WAITING_RISK_CONFIRMATION,
    WAITING_OA_ATTACHMENTS,
    WAITING_OA_CONFIRMATION,
    WAITING_NEXT_FILING
}
