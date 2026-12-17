package com.h3d1.recon.eval;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class EvaluationCalculator {
    private EvaluationCalculator() {}

    public static EvaluationResult calculate(
            Set<String> expectedMatches,
            Set<String> actualMatches,
            Map<String, String> expectedBreaks,
            Map<String, String> actualBreaks,
            long statementLines,
            long elapsedMillis) {
        int truePositives = 0;
        int falsePositives = 0;
        for (String match : actualMatches) {
            if (expectedMatches.contains(match)) {
                truePositives++;
            } else {
                falsePositives++;
            }
        }
        int falseNegatives = 0;
        for (String match : expectedMatches) {
            if (!actualMatches.contains(match)) {
                falseNegatives++;
            }
        }

        double precision = truePositives + falsePositives == 0
                ? 0.0
                : truePositives * 1.0 / (truePositives + falsePositives);
        double recall = truePositives + falseNegatives == 0
                ? 0.0
                : truePositives * 1.0 / (truePositives + falseNegatives);
        double autoMatchRate = expectedMatches.isEmpty()
                ? 0.0
                : truePositives * 1.0 / expectedMatches.size();

        Map<String, BreakAccuracy> breaks = new HashMap<>();
        Set<String> categories = new HashSet<>();
        categories.addAll(expectedBreaks.values());
        for (String category : categories) {
            int correct = 0;
            int total = 0;
            for (Map.Entry<String, String> expected : expectedBreaks.entrySet()) {
                if (!expected.getValue().equals(category)) continue;
                total++;
                if (category.equals(actualBreaks.get(expected.getKey()))) {
                    correct++;
                }
            }
            breaks.put(category, new BreakAccuracy(correct, total));
        }

        double throughput = elapsedMillis <= 0
                ? 0.0
                : statementLines * 1000.0 / elapsedMillis;
        return new EvaluationResult(
                truePositives,
                falsePositives,
                falseNegatives,
                precision,
                recall,
                autoMatchRate,
                Map.copyOf(breaks),
                throughput);
    }

    public static Map<String, String> groupBreaks(Map<String, String> truthBreaks) {
        Map<String, String> grouped = new HashMap<>();
        for (Map.Entry<String, String> entry : truthBreaks.entrySet()) {
            grouped.put(entry.getKey(), entry.getValue());
        }
        return grouped;
    }
}
