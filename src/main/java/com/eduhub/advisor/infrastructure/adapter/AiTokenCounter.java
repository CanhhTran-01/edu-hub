package com.eduhub.advisor.infrastructure.adapter;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import com.knuddels.jtokkit.api.IntArrayList;
import org.springframework.stereotype.Component;

/** Dùng cùng bộ đếm với chunker để giới hạn ngữ cảnh nhất quán; token của provider có thể khác. */
@Component
public class AiTokenCounter {
    private final Encoding encoding = Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);

    public int countTokens(String text) {
        return encoding.countTokens(text);
    }

    int[] findTokenByteOffsets(String text) {
        var encodedTokens = encoding.encode(text);
        var singleToken = new IntArrayList(1);
        singleToken.add(0);
        int[] byteOffsets = new int[encodedTokens.size() + 1];
        for (int tokenIndex = 0; tokenIndex < encodedTokens.size(); tokenIndex++) {
            singleToken.set(0, encodedTokens.get(tokenIndex));
            byteOffsets[tokenIndex + 1] = byteOffsets[tokenIndex] + encoding.decodeBytes(singleToken).length;
        }
        return byteOffsets;
    }
}
