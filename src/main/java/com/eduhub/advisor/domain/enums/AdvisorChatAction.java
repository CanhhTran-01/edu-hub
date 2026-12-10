package com.eduhub.advisor.domain.enums;

/** Hướng xử lý nội bộ của một lượt chat Advisor. */
public enum AdvisorChatAction {
    RAG_ONLY,
    RUN_AGENT,
    HYBRID,
    ASK_CLARIFICATION,
    OUT_OF_SCOPE
}
