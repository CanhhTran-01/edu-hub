package com.eduhub.aiassistant.application.port;

import com.eduhub.aiassistant.application.service.AdvisorChatExecution;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

/** Ranh giới model Agent; protocol/tool signatures của provider chỉ nằm trong adapter. */
public interface AiAdvisorModelPort {
    String answer(AdvisorChatExecution execution, List<ConversationExchange> history);

    /** Một nhận xét định tính cho popup, không dùng history hoặc vòng tool calling của chat. */
    String commentOnSimulation(String verifiedSimulationJson);

    /** Gửi văn bản theo từng đoạn model trả về, trong thời gian còn lại của lượt phân tích. */
    void streamSimulationComment(String verifiedSimulationJson, Duration remainingTime, Consumer<String> onText);

    record ConversationExchange(String userQuestion, String assistantReply) {}
}
