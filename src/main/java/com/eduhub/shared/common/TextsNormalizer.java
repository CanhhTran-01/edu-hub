package com.eduhub.shared.common;

import java.text.Collator;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.Locale;

public final class TextsNormalizer {
    private TextsNormalizer() {}

    /** Cắt khoảng trắng hai đầu và giữ riêng giá trị null với chuỗi rỗng. */
    public static String trimNullableText(String text) {
        return text == null ? null : text.trim();
    }

    public static String normalizeOptionalText(String value) {
        if (value == null) return null;
        String result = Normalizer.normalize(value, Normalizer.Form.NFC).strip().replaceAll("\\s+", " ");
        return result.isEmpty() ? null : result;
    }

    public static String normalizeKey(String value) {
        String normalized = normalizeOptionalText(value);
        return normalized == null ? "" : normalized.toUpperCase(Locale.ROOT);
    }

    /** Lấy chữ cái đầu mỗi từ sau khi bỏ dấu. Chuỗi rỗng cho biết không có chữ cái A–Z để lấy. */
    public static String extractAsciiInitials(String text) {
        if (text == null) return "";
        String normalizedText = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toUpperCase(Locale.ROOT);
        StringBuilder initials = new StringBuilder();
        for (String word : normalizedText.split("[^A-Z]+")) {
            if (!word.isEmpty()) initials.append(word.charAt(0));
        }
        return initials.toString();
    }

    public static String normalizeEmail(String value) {
        String result = normalizeOptionalText(value);
        return result == null ? null : result.toLowerCase(Locale.ROOT);
    }

    public static String normalizeCitizenId(String value) {
        String result = normalizeOptionalText(value);
        return result == null ? null : result.replaceAll("\\s+", "");
    }

    public static Comparator<String> vietnameseNameOrder() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("vi"));
        collator.setStrength(Collator.SECONDARY);
        return Comparator.comparing(TextsNormalizer::extractGivenName, collator)
                .thenComparing(TextsNormalizer::normalizeKey, collator);
    }

    private static String extractGivenName(String value) {
        String normalized = normalizeKey(value);
        return normalized.substring(normalized.lastIndexOf(' ') + 1);
    }
}
