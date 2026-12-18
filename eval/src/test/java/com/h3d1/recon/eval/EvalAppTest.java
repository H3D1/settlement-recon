package com.h3d1.recon.eval;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class EvalAppTest {
    @Test
    void excludesBreakRowsFromPairsAndKeepsInternalOnlyExceptions(@TempDir Path tempDir)
            throws Exception {
        Path truthFile = tempDir.resolve("truth.csv");
        Path actualFile = tempDir.resolve("matches.csv");
        Files.writeString(truthFile, """
                statement_line_id,internal_txn_id,expected_break
                10,1,
                10,2,
                11,3,AMOUNT_MISMATCH
                ,4,MISSING_IN_BANK
                """);
        Files.writeString(actualFile, """
                statement_line_id,internal_txn_id,rule,actual_break
                10,1,MANY_TO_ONE,
                10,2,MANY_TO_ONE,
                11,3,,AMOUNT_MISMATCH
                ,4,,MISSING_IN_BANK
                20,9,MANY_TO_ONE,
                21,10,,UNEXPLAINED_FEE
                """);

        EvalApp.TruthData truth = EvalApp.loadTruth(truthFile);
        EvalApp.ActualData actual = EvalApp.loadActual(actualFile);
        EvaluationResult result = EvaluationCalculator.calculate(
                truth.matches(),
                actual.matches(),
                truth.breaks(),
                actual.breaks(),
                actual.rules(),
                2,
                1000);

        assertThat(truth.matches()).containsExactlyInAnyOrder("10:1", "10:2");
        assertThat(actual.matches()).containsExactlyInAnyOrder("10:1", "10:2", "20:9");
        assertThat(result.truePositives()).isEqualTo(2);
        assertThat(result.falsePositives()).isEqualTo(1);
        assertThat(result.falseNegatives()).isZero();
        assertThat(result.autoMatchRate()).isEqualTo(1.0);
        assertThat(result.falsePositivesByRule()).containsEntry("MANY_TO_ONE", 1);
        assertThat(result.breakConfusion())
                .containsEntry("AMOUNT_MISMATCH", java.util.Map.of("AMOUNT_MISMATCH", 1))
                .containsEntry("MISSING_IN_BANK", java.util.Map.of("MISSING_IN_BANK", 1))
                .containsEntry("UNEXPECTED", java.util.Map.of("UNEXPLAINED_FEE", 1));
    }
}
