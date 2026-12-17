package com.h3d1.recon.eval;

import java.io.BufferedReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public class EvalApp {
    public static void main(String[] args) throws Exception {
        Path truth = Path.of(args.length > 0 ? args[0] : "truth.csv");
        Path matches = Path.of(args.length > 1 ? args[1] : "matches.csv");
        int tp = 0, fp = 0, fn = 0;
        Set<String> expected = new HashSet<>();
        Set<String> actual = new HashSet<>();
        try (BufferedReader r = Files.newBufferedReader(truth)) {
            r.readLine();
            for (String line; (line = r.readLine()) != null;) {
                String[] f = line.split(",", -1);
                if (f.length > 1 && !f[1].isBlank()) expected.add(f[0] + ":" + f[1]);
            }
        }
        if (Files.exists(matches)) try (BufferedReader r = Files.newBufferedReader(matches)) {
            r.readLine();
            for (String line; (line = r.readLine()) != null;) actual.add(line.trim());
        }
        for (String pair : actual) if (expected.contains(pair)) tp++; else fp++;
        for (String pair : expected) if (!actual.contains(pair)) fn++;
        double precision = tp + fp == 0 ? 1.0 : (double) tp / (tp + fp);
        double recall = tp + fn == 0 ? 1.0 : (double) tp / (tp + fn);
        double autoMatchRate = expected.isEmpty() ? 1.0 : (double) tp / expected.size();
        String report = "# Evaluation metrics\n\n" +
                "| Metric | Result |\n|---|---:|\n" +
                "| Auto-match rate | " + String.format("%.2f%%", autoMatchRate * 100) + " |\n" +
                "| Precision | " + String.format("%.2f%%", precision * 100) + " |\n" +
                "| Recall | " + String.format("%.2f%%", recall * 100) + " |\n";
        Files.writeString(Path.of("docs/metrics.md"), report);
        System.out.print(report);
    }
}
