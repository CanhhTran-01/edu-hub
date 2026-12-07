package com.eduhub.edu_hub.aiassistant.application.port;

import com.eduhub.edu_hub.aiassistant.application.service.AdvisorChatExecution;
import java.util.List;

/** Ranh giới model Agent; protocol/tool signatures của provider chỉ nằm trong adapter. */
public interface AiAdvisorModelPort {
    String answer(AdvisorChatExecution execution, List<ConversationMessage> history);

    /** Một nhận xét định tính cho popup, không dùng history hoặc vòng tool calling của chat. */
    String commentOnSimulation(String verifiedSimulationJson);

    record ConversationMessage(String role, String content) {}
}
