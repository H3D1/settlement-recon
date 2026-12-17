package com.h3d1.recon.generator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeneratorAppTest {
    @Test
    void duplicateTruthRowsReferToCopiesOfEarlierBankLines(@TempDir Path output) throws Exception {
        GeneratorApp app = new GeneratorApp();
        app.n = 1000;
        app.seed = 42;
        app.out = output;
        app.noise = "default";
        app.run();
        Path repeatedOutput = output.resolve("repeated");
        GeneratorApp repeatedApp = new GeneratorApp();
        repeatedApp.n = 1000;
        repeatedApp.seed = 42;
        repeatedApp.out = repeatedOutput;
        repeatedApp.noise = "default";
        repeatedApp.run();

        assertArrayEquals(
                Files.readAllBytes(output.resolve("internal.csv")),
                Files.readAllBytes(repeatedOutput.resolve("internal.csv")));
        assertArrayEquals(
                Files.readAllBytes(output.resolve("bank.csv")),
                Files.readAllBytes(repeatedOutput.resolve("bank.csv")));
        assertArrayEquals(
                Files.readAllBytes(output.resolve("truth.csv")),
                Files.readAllBytes(repeatedOutput.resolve("truth.csv")));

        Map<Long, String> linePayloads = new HashMap<>();
        var bankLines = Files.readAllLines(output.resolve("bank.csv"));
        for (int i = 1; i < bankLines.size(); i++) {
            String line = bankLines.get(i);
            String[] fields = line.split(",", -1);
            linePayloads.put(Long.parseLong(fields[0]),
                    String.join(",", Arrays.copyOfRange(fields, 2, fields.length)));
        }

        int duplicates = 0;
        var truthLines = Files.readAllLines(output.resolve("truth.csv"));
        for (int i = 1; i < truthLines.size(); i++) {
            String line = truthLines.get(i);
            String[] fields = line.split(",", -1);
            if (!"DUPLICATE".equals(fields[2])) continue;

            long duplicateId = Long.parseLong(fields[0]);
            String duplicatePayload = linePayloads.get(duplicateId);
            assertTrue(linePayloads.entrySet().stream()
                    .anyMatch(entry -> entry.getKey() < duplicateId
                            && duplicatePayload.equals(entry.getValue())));
            duplicates++;
        }

        assertEquals(2, duplicates);
    }
}
