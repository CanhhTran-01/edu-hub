package com.eduhub.advisor.infrastructure.adapter;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.eduhub.advisor.application.port.DocumentChunkingPort;
import com.eduhub.advisor.application.port.KnowledgeChunkPort.ChunkContent;
import com.eduhub.advisor.infrastructure.config.AiRagProperties;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Chia văn bản theo số token; giữ số trang do bộ đọc tệp cung cấp để định vị trích dẫn. */
@Component
public class TokenDocumentChunker implements DocumentChunkingPort {
    private static final int MINIMUM_PUNCTUATION_CUT_CHARACTERS = 350;

    private final int chunkSize;
    private final int chunkOverlap;
    private final AiTokenCounter tokenCounter;

    public TokenDocumentChunker(AiRagProperties properties, AiTokenCounter tokenCounter) {
        this.tokenCounter = tokenCounter;
        this.chunkSize = properties.getChunkSize();
        this.chunkOverlap = properties.getChunkOverlap();
    }

    @Override
    public List<ChunkContent> chunk(String text, Integer pageNumber) {
        if (text.isBlank()) return List.of();
        // TODO(DOCUMENT_STRUCTURE_CHUNKING): Chưa chia theo Điều/Chương/Mục/Khoản để giữ luồng nạp đơn giản;
        // chỉ bổ sung khi cần giữ ngữ cảnh theo cấu trúc và đã có tiêu chí đánh giá truy xuất.
        String trimmedText = text.trim();
        byte[] utf8Text = trimmedText.getBytes(UTF_8);
        int[] tokenByteOffsets = tokenCounter.findTokenByteOffsets(trimmedText);
        int totalTokens = tokenByteOffsets.length - 1;
        List<ChunkContent> chunks = new ArrayList<>();

        int startToken = 0;
        int previousEndToken = 0;
        while (startToken < totalTokens) {
            int endToken = Math.min(startToken + chunkSize, totalTokens);
            while (!isCharacterBoundary(utf8Text, tokenByteOffsets[endToken])) endToken--;
            if (endToken < totalTokens) {
                int earliestPreferredEnd = Math.max(previousEndToken, startToken + chunkOverlap);
                endToken = preferPunctuation(utf8Text, tokenByteOffsets, startToken, endToken, earliestPreferredEnd);
            }

            // Ranh giới mới có thể đổi cách mã hóa. Đếm lại chính văn bản sẽ gửi đi để bảo đảm giới hạn.
            int startByte = tokenByteOffsets[startToken];
            String chunkText = readChunkText(utf8Text, startByte, tokenByteOffsets[endToken]);
            int chunkTokens = tokenCounter.countTokens(chunkText);
            while (chunkTokens > chunkSize) {
                do {
                    endToken--;
                } while (!isCharacterBoundary(utf8Text, tokenByteOffsets[endToken]));
                chunkText = readChunkText(utf8Text, startByte, tokenByteOffsets[endToken]);
                chunkTokens = tokenCounter.countTokens(chunkText);
            }
            if (!chunkText.isBlank()) chunks.add(new ChunkContent(chunkText, pageNumber, chunkTokens));
            if (endToken == totalTokens) break;

            // Giữ phần cuối trong cùng trang. Nếu token nằm giữa một ký tự, bắt đầu từ ký tự đầy đủ tiếp theo.
            previousEndToken = endToken;
            startToken = Math.max(startToken + 1, endToken - chunkOverlap);
            while (!isCharacterBoundary(utf8Text, tokenByteOffsets[startToken])) startToken++;
        }
        return List.copyOf(chunks);
    }

    private int preferPunctuation(
            byte[] utf8Text, int[] tokenByteOffsets, int startToken, int endToken, int earliestPreferredEnd) {
        int startByte = tokenByteOffsets[startToken];
        for (int candidateEnd = endToken; candidateEnd > earliestPreferredEnd; candidateEnd--) {
            int endByte = tokenByteOffsets[candidateEnd];
            byte lastByte = utf8Text[endByte - 1];
            if ((lastByte == '.' || lastByte == '?' || lastByte == '!' || lastByte == '\n')
                    && isCharacterBoundary(utf8Text, endByte)
                    && readChunkText(utf8Text, startByte, endByte).length() > MINIMUM_PUNCTUATION_CUT_CHARACTERS) {
                return candidateEnd;
            }
        }
        return endToken;
    }

    private static String readChunkText(byte[] utf8Text, int startByte, int endByte) {
        return new String(utf8Text, startByte, endByte - startByte, UTF_8).trim();
    }

    private static boolean isCharacterBoundary(byte[] utf8Text, int byteOffset) {
        return byteOffset == utf8Text.length || (utf8Text[byteOffset] & 0xC0) != 0x80;
    }
}
