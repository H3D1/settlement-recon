package com.h3d1.recon.eval;

import java.util.Map;

public record EvaluationResult(
        int truePositives,
        int falsePositives,
        int falseNegatives,
        double precision,
        double recall,
        double autoMatchRate,
        Map<String, BreakAccuracy> breakAccuracy,
        Map<String, Map<String, Integer>> breakConfusion,
        Map<String, Integer> falsePositivesByRule,
        double throughputLinesPerSecond) {}
