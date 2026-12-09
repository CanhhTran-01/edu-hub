package com.eduhub.aiassistant.domain.policy;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Điểm theo cả câu chữ và độ phủ ngữ nghĩa của toàn tài liệu. */
public final class KnowledgeDocumentSimilarityPolicy {
    private static final int PHRASE_LENGTH = 5;
    private static final double PHRASE_WEIGHT = 0.60;
    private static final double EMBEDDING_WEIGHT = 0.40;
    private static final double SCORE_COMPARISON_TOLERANCE = 1e-12;
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+");

    private KnowledgeDocumentSimilarityPolicy() {}

    public static Set<String> extractPhrases(List<String> chunkTexts) {
        Set<String> phrases = new HashSet<>();
        for (String chunkText : chunkTexts) {
            var words = WORD.matcher(
                    Normalizer.normalize(chunkText, Normalizer.Form.NFC).toLowerCase(Locale.ROOT));
            Deque<String> phraseWords = new ArrayDeque<>(PHRASE_LENGTH);
            boolean hasFullPhrase = false;
            while (words.find()) {
                phraseWords.addLast(words.group());
                if (phraseWords.size() == PHRASE_LENGTH) {
                    phrases.add(String.join(" ", phraseWords));
                    phraseWords.removeFirst();
                    hasFullPhrase = true;
                }
            }
            // Đoạn ngắn vẫn có thể đối chiếu chính xác theo toàn bộ cụm từ của đoạn.
            if (!hasFullPhrase && !phraseWords.isEmpty()) {
                phrases.add(String.join(" ", phraseWords));
            }
        }
        return phrases;
    }

    public static double scorePhraseSimilarity(Set<String> uploadPhrases, Set<String> sourcePhrases) {
        if (uploadPhrases.isEmpty() || sourcePhrases.isEmpty()) return 0;
        var smaller = uploadPhrases.size() <= sourcePhrases.size() ? uploadPhrases : sourcePhrases;
        var larger = smaller == uploadPhrases ? sourcePhrases : uploadPhrases;
        long sharedPhraseCount = smaller.stream().filter(larger::contains).count();
        return (2.0 * sharedPhraseCount) / (uploadPhrases.size() + (double) sourcePhrases.size());
    }

    public static double weightedSimilarity(double phraseSimilarity, double semanticCoverage) {
        return PHRASE_WEIGHT * phraseSimilarity + EMBEDDING_WEIGHT * semanticCoverage;
    }

    public static boolean meetsThreshold(double score, double threshold) {
        return score >= threshold - SCORE_COMPARISON_TOLERANCE;
    }

    public static List<double[]> normalizeEmbeddings(List<float[]> embeddings) {
        return embeddings.stream()
                .map(KnowledgeDocumentSimilarityPolicy::normalizeEmbedding)
                .toList();
    }

    public static double scoreSemanticCoverage(
            List<double[]> normalizedUploadEmbeddings, List<float[]> sourceEmbeddings, double minimumChunkCosine) {
        if (normalizedUploadEmbeddings.isEmpty() || sourceEmbeddings.isEmpty()) return 0;
        var normalizedSourceEmbeddings = normalizeEmbeddings(sourceEmbeddings);
        boolean[] matchedSources = new boolean[normalizedSourceEmbeddings.size()];
        int matchedUploads = 0;
        // Mỗi cặp đoạn được so tối đa một lần và cập nhật độ phủ theo cả hai chiều.
        for (double[] uploadEmbedding : normalizedUploadEmbeddings) {
            boolean uploadMatched = false;
            for (int sourceIndex = 0; sourceIndex < normalizedSourceEmbeddings.size(); sourceIndex++) {
                if (uploadMatched && matchedSources[sourceIndex]) continue;
                if (meetsThreshold(
                        cosineSimilarity(uploadEmbedding, normalizedSourceEmbeddings.get(sourceIndex)),
                        minimumChunkCosine)) {
                    uploadMatched = true;
                    matchedSources[sourceIndex] = true;
                }
            }
            if (uploadMatched) matchedUploads++;
        }
        int matchedSourceCount = 0;
        for (boolean matched : matchedSources) {
            if (matched) matchedSourceCount++;
        }
        double uploadCoverage = (double) matchedUploads / normalizedUploadEmbeddings.size();
        double sourceCoverage = (double) matchedSourceCount / matchedSources.length;
        return (uploadCoverage + sourceCoverage) / 2;
    }

    private static double[] normalizeEmbedding(float[] embedding) {
        double squaredLength = 0;
        for (float component : embedding) squaredLength += (double) component * component;
        double length = Math.sqrt(squaredLength);
        double[] normalized = new double[embedding.length];
        for (int index = 0; index < embedding.length; index++) {
            normalized[index] = embedding[index] / length;
        }
        return normalized;
    }

    private static double cosineSimilarity(double[] normalizedUploadEmbedding, double[] normalizedSourceEmbedding) {
        double score = 0;
        for (int dimension = 0; dimension < normalizedUploadEmbedding.length; dimension++) {
            score += normalizedUploadEmbedding[dimension] * normalizedSourceEmbedding[dimension];
        }
        return score;
    }
}
