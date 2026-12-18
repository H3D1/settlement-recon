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
                actual.rules(),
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
        report.append("Auto-match rate is the share of truth-positive statement lines whose complete ")
                .append("transaction associations are correct. Precision and recall are measured over ")
                .append("statement-line/transaction pairs; expected breaks and engine exceptions are not ")
                .append("counted as matches.\n\n");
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

        if (!result.falsePositivesByRule().isEmpty()) {
            report.append("\n### False-positive pairs by matching rule\n\n");
            report.append("| Rule | False positives |\n|---|---:|\n");
            result.falsePositivesByRule().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> report.append("| ")
                            .append(entry.getKey())
                            .append(" | ")
                            .append(entry.getValue())
                            .append(" |\n"));
        }

        if (!result.breakAccuracy().isEmpty()) {
            report.append("\n### Break-category summary\n\n");
            report.append("| Category | Expected | Engine classified | Correct | Precision | Recall |\n");
            report.append("|---|---:|---:|---:|---:|---:|\n");
            result.breakAccuracy().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> {
                        BreakAccuracy accuracy = entry.getValue();
                        report.append("| ").append(entry.getKey())
                                .append(" | ").append(accuracy.total())
                                .append(" | ").append(accuracy.predicted())
                                .append(" | ").append(accuracy.correct())
                                .append(" | ");
                        if (accuracy.predicted() == 0) {
                            report.append("N/A");
                        } else {
                            report.append(String.format(Locale.ROOT, "%.2f%%",
                                    accuracy.precisionPercentage()));
                        }
                        report.append(" | ");
                        if (accuracy.total() == 0) {
                            report.append("N/A");
                        } else {
                            report.append(String.format(Locale.ROOT, "%.2f%%", accuracy.percentage()));
                        }
                        report.append(" |\n");
                    });

            report.append("\n### Break-classification confusion matrix\n\n");
            report.append("Rows are expected outcomes; columns are engine outcomes. ")
                    .append("`UNCLASSIFIED` means no exception was recorded; `UNEXPECTED` ")
                    .append("means the engine reported a break where truth expected none.\n\n");
            Set<String> predictedCategories = new java.util.TreeSet<>();
            result.breakConfusion().values().forEach(row -> predictedCategories.addAll(row.keySet()));
            predictedCategories.add("UNCLASSIFIED");
            report.append("| Expected \\\\ Engine | ")
                    .append(String.join(" | ", predictedCategories))
                    .append(" |\n|---|");
            predictedCategories.forEach(category -> report.append("---:|"));
            report.append("\n");
            Set<String> expectedCategories = new java.util.TreeSet<>(result.breakConfusion().keySet());
            for (String expectedCategory : expectedCategories) {
                report.append("| ").append(expectedCategory).append(" | ");
                Map<String, Integer> row = result.breakConfusion().get(expectedCategory);
                report.append(predictedCategories.stream()
                        .map(category -> Integer.toString(row.getOrDefault(category, 0)))
                        .collect(java.util.stream.Collectors.joining(" | ")));
                report.append(" |\n");
            }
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
                if (!internalTxnId.isBlank()
                        && !statementLineId.isBlank()
                        && (fields.length < 3 || fields[2].trim().isBlank())) {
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
        Map<String, String> rules = new HashMap<>();
        if (!Files.exists(path)) return new ActualData(matches, breaks, rules);
        try (BufferedReader reader = Files.newBufferedReader(path)) {
            Map<String, Integer> columns = headerColumns(reader.readLine());
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = csv(line);
                if (fields.length < 2) continue;
                String statementLineId = column(fields, columns, "statement_line_id", 0);
                String internalTxnId = column(fields, columns, "internal_txn_id", 1);
                String rule = column(fields, columns, "rule", -1);
                String actualBreak = column(fields, columns, "actual_break", fields.length - 1);
                if (!statementLineId.isBlank()
                        && !internalTxnId.isBlank()
                        && actualBreak.isBlank()) {
                    String match = statementLineId + ":" + internalTxnId;
                    matches.add(match);
                    if (!rule.isBlank()) rules.put(match, rule);
                }
                if (!actualBreak.isBlank()) {
                    String key = statementLineId.isBlank()
                            ? "txn:" + internalTxnId
                            : statementLineId;
                    breaks.put(key, actualBreak);
                }
            }
        }
        return new ActualData(matches, breaks, rules);
    }

    private static Map<String, Integer> headerColumns(String header) {
        Map<String, Integer> columns = new HashMap<>();
        if (header != null) {
            String[] names = csv(header);
            for (int i = 0; i < names.length; i++) {
                columns.put(names[i].trim().toLowerCase(Locale.ROOT), i);
            }
        }
        return columns;
    }

    private static String column(
            String[] fields,
            Map<String, Integer> columns,
            String name,
            int fallback) {
        int index = columns.getOrDefault(name, fallback);
        return index < 0 || index >= fields.length ? "" : fields[index].trim();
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
    record ActualData(
            Set<String> matches,
            Map<String, String> breaks,
            Map<String, String> rules) {}
}
