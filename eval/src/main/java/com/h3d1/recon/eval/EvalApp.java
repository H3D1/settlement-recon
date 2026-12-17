package com.h3d1.recon.eval;

import java.io.BufferedReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class EvalApp {
    public static void main(String[] args) throws Exception {
        String truthArg = argument(args, "--truth", "truth.csv");
        String matchesArg = argument(args, "--matches", "matches.csv");
        String outputArg = argument(args, "--output", "docs/metrics.md");
        String scenario = argument(args, "--scenario", "default");
        long seed = Long.parseLong(argument(args, "--seed", "42"));
        int n = Integer.parseInt(argument(args, "--n", "100000"));
        long throughputLines = Long.parseLong(argument(args, "--throughput-lines", "0"));
        long elapsedMillis = Long.parseLong(argument(args, "--elapsed-millis", "0"));

        TruthData truth = loadTruth(Path.of(truthArg));
        ActualData actual = loadActual(Path.of(matchesArg));
        EvaluationResult result = EvaluationCalculator.calculate(
                truth.matches(),
                actual.matches(),
                truth.breaks(),
                actual.breaks(),
                throughputLines,
                elapsedMillis);

        String report = render(scenario, seed, n, result);
        Path output = Path.of(outputArg);
        Path parent = output.getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(output, report);
        System.out.print(report);
    }

    static String render(String scenario, long seed, int n, EvaluationResult result) {
        StringBuilder report = new StringBuilder();
        report.append("# Evaluation metrics\n\n");
        report.append("> Synthetic data only. Seed: ").append(seed).append("; N: ").append(n).append("\n\n");
        report.append("## Scenario: ").append(scenario).append("\n\n");
        report.append("| Metric | Result |\n|---|---:|\n");
        report.append("| True positives | ").append(result.truePositives()).append(" |\n");
        report.append("| False positives | ").append(result.falsePositives()).append(" |\n");
        report.append("| False negatives | ").append(result.falseNegatives()).append(" |\n");
        report.append("| Auto-match rate | ")
                .append(String.format(Locale.ROOT, "%.2f%%", result.autoMatchRate() * 100)).append(" |\n");
        report.append("| Precision | ")
                .append(String.format(Locale.ROOT, "%.2f%%", result.precision() * 100)).append(" |\n");
        report.append("| Recall | ")
                .append(String.format(Locale.ROOT, "%.2f%%", result.recall() * 100)).append(" |\n");
        report.append("| Throughput | ");
        if (result.throughputLinesPerSecond() == 0.0) {
            report.append("Not measured");
        } else {
            report.append(String.format(Locale.ROOT, "%.0f lines/sec", result.throughputLinesPerSecond()));
        }
        report.append(" |\n");

        if (!result.breakAccuracy().isEmpty()) {
            report.append("\n| Break category | Correct | Total | Accuracy |\n");
            report.append("|---|---:|---:|---:|\n");
            result.breakAccuracy().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> {
                        BreakAccuracy accuracy = entry.getValue();
                        report.append("| ").append(entry.getKey())
                                .append(" | ").append(accuracy.correct())
                                .append(" | ").append(accuracy.total())
                                .append(" | ").append(String.format(Locale.ROOT, "%.2f%%", accuracy.percentage()))
                                .append(" |\n");
                    });
        }
        return report.toString();
    }

    static TruthData loadTruth(Path path) throws Exception {
        Set<String> matches = new HashSet<>();
        Map<String, String> breaks = new HashMap<>();
        try (BufferedReader reader = Files.newBufferedReader(path)) {
            reader.readLine();
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = csv(line);
                if (fields.length < 2) continue;
                String statementLineId = fields[0].trim();
                String internalTxnId = fields[1].trim();
                if (!internalTxnId.isBlank()) {
                    matches.add(statementLineId + ":" + internalTxnId);
                }
                if (fields.length >= 3 && !fields[2].trim().isBlank()) {
                    String key = statementLineId.isBlank()
                            ? "txn:" + internalTxnId
                            : statementLineId;
                    breaks.put(key, fields[2].trim());
                }
            }
        }
        return new TruthData(matches, breaks);
    }

    static ActualData loadActual(Path path) throws Exception {
        Set<String> matches = new HashSet<>();
        Map<String, String> breaks = new HashMap<>();
        if (!Files.exists(path)) return new ActualData(matches, breaks);
        try (BufferedReader reader = Files.newBufferedReader(path)) {
            reader.readLine();
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = csv(line);
                if (fields.length < 2) continue;
                String statementLineId = fields[0].trim();
                String internalTxnId = fields[1].trim();
                if (!internalTxnId.isBlank()) {
                    matches.add(statementLineId + ":" + internalTxnId);
                }
                if (fields.length >= 3 && !fields[2].trim().isBlank()) {
                    String key = statementLineId.isBlank()
                            ? "txn:" + internalTxnId
                            : statementLineId;
                    breaks.put(key, fields[2].trim());
                }
            }
        }
        return new ActualData(matches, breaks);
    }

    static String[] csv(String line) {
        return line.split(",", -1);
    }

    static String argument(String[] args, String name, String defaultValue) {
        for (int i = 0; i < args.length - 1; i++) {
            if (name.equals(args[i])) return args[i + 1];
        }
        return defaultValue;
    }

    record TruthData(Set<String> matches, Map<String, String> breaks) {}
    record ActualData(Set<String> matches, Map<String, String> breaks) {}
}
