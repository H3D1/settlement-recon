package com.h3d1.recon.eval;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class EvaluationCalculator {
    private EvaluationCalculator() {}

    public static EvaluationResult calculate(
            Set<String> expectedMatches,
            Set<String> actualMatches,
            Map<String, String> expectedBreaks,
            Map<String, String> actualBreaks,
            long statementLines,
            long elapsedMillis) {
        return calculate(
                expectedMatches,
                actualMatches,
                expectedBreaks,
                actualBreaks,
                Map.of(),
                statementLines,
                elapsedMillis);
    }

    public static EvaluationResult calculate(
            Set<String> expectedMatches,
            Set<String> actualMatches,
            Map<String, String> expectedBreaks,
            Map<String, String> actualBreaks,
            Map<String, String> actualRules,
            long statementLines,
            long elapsedMillis) {
        int truePositives = 0;
        int falsePositives = 0;
        Map<String, Integer> falsePositivesByRule = new HashMap<>();
        for (String match : actualMatches) {
            if (expectedMatches.contains(match)) {
                truePositives++;
            } else {
                falsePositives++;
                falsePositivesByRule.merge(
                        actualRules.getOrDefault(match, "UNRECORDED"),
                        1,
                        Integer::sum);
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
        Map<String, Map<String, Integer>> breakConfusion = new HashMap<>();
        for (Map.Entry<String, String> expected : expectedBreaks.entrySet()) {
            String predicted = actualBreaks.getOrDefault(expected.getKey(), "UNCLASSIFIED");
            increment(breakConfusion, expected.getValue(), predicted);
        }
        actualBreaks.forEach((key, category) -> {
            if (!expectedBreaks.containsKey(key)) {
                increment(breakConfusion, "UNEXPECTED", category);
            }
        });

        Set<String> categories = new TreeSet<>(expectedBreaks.values());
        categories.addAll(actualBreaks.values());
        Map<String, BreakAccuracy> breaks = new HashMap<>();
        for (String category : categories) {
            int expectedCount = (int) expectedBreaks.values().stream()
                    .filter(category::equals)
                    .count();
            int predictedCount = (int) actualBreaks.values().stream()
                    .filter(category::equals)
                    .count();
            int correct = breakConfusion.getOrDefault(category, Map.of())
                    .getOrDefault(category, 0);
            breaks.put(category, new BreakAccuracy(correct, expectedCount, predictedCount));
        }

        Map<String, Set<String>> expectedByLine = groupMatches(expectedMatches);
        Map<String, Set<String>> actualByLine = groupMatches(actualMatches);
        long fullyMatchedLines = expectedByLine.entrySet().stream()
                .filter(entry -> entry.getValue().equals(
                        actualByLine.getOrDefault(entry.getKey(), Set.of())))
                .count();
        double autoMatchRate = expectedByLine.isEmpty()
                ? 0.0
                : fullyMatchedLines * 1.0 / expectedByLine.size();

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
                immutableConfusion(breakConfusion),
                Map.copyOf(falsePositivesByRule),
                throughput);
    }

    private static Map<String, Set<String>> groupMatches(Set<String> matches) {
        Map<String, Set<String>> grouped = new HashMap<>();
        for (String match : matches) {
            int separator = match.indexOf(':');
            if (separator <= 0 || separator == match.length() - 1) continue;
            grouped.computeIfAbsent(match.substring(0, separator), key -> new HashSet<>())
                    .add(match.substring(separator + 1));
        }
        return grouped;
    }

    private static void increment(
            Map<String, Map<String, Integer>> confusion,
            String expected,
            String predicted) {
        confusion.computeIfAbsent(expected, key -> new HashMap<>())
                .merge(predicted, 1, Integer::sum);
    }

    private static Map<String, Map<String, Integer>> immutableConfusion(
            Map<String, Map<String, Integer>> confusion) {
        Map<String, Map<String, Integer>> immutable = new HashMap<>();
        confusion.forEach((expected, predictions) ->
                immutable.put(expected, Map.copyOf(predictions)));
        return Map.copyOf(immutable);
    }
}
