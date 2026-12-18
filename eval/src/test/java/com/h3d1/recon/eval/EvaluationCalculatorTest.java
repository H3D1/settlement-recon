package com.h3d1.recon.eval;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationCalculatorTest {
    @Test
    void calculatesPairMetricsAndCompleteLineAutoMatchRate() {
        EvaluationResult result = EvaluationCalculator.calculate(
                Set.of("10:1", "10:2", "11:3"),
                Set.of("10:1", "11:3", "12:4"),
                Map.of(),
                Map.of(),
                100,
                100);

        assertThat(result.truePositives()).isEqualTo(2);
        assertThat(result.falsePositives()).isEqualTo(1);
        assertThat(result.falseNegatives()).isEqualTo(1);
        assertThat(result.precision()).isEqualTo(2.0 / 3.0);
        assertThat(result.recall()).isEqualTo(2.0 / 3.0);
        assertThat(result.autoMatchRate()).isEqualTo(0.5);
        assertThat(result.throughputLinesPerSecond()).isEqualTo(1000.0);
    }

    @Test
    void includesMissedAndUnexpectedBreaksInConfusionMatrix() {
        EvaluationResult result = EvaluationCalculator.calculate(
                Set.of(),
                Set.of(),
                Map.of(
                        "10", "DUPLICATE",
                        "11", "MISSING_INTERNAL",
                        "12", "AMOUNT_MISMATCH"),
                Map.of(
                        "10", "DUPLICATE",
                        "11", "AMBIGUOUS",
                        "13", "UNEXPLAINED_FEE"),
                0,
                0);

        assertThat(result.breakAccuracy().get("DUPLICATE").correct()).isEqualTo(1);
        assertThat(result.breakAccuracy().get("DUPLICATE").total()).isEqualTo(1);
        assertThat(result.breakAccuracy().get("DUPLICATE").predicted()).isEqualTo(1);
        assertThat(result.breakAccuracy().get("DUPLICATE").percentage()).isEqualTo(100.0);
        assertThat(result.breakAccuracy().get("MISSING_INTERNAL").precisionPercentage()).isZero();
        assertThat(result.breakAccuracy().get("MISSING_INTERNAL").percentage()).isEqualTo(0.0);
        assertThat(result.breakAccuracy().get("UNEXPLAINED_FEE").total()).isZero();
        assertThat(result.breakAccuracy().get("UNEXPLAINED_FEE").predicted()).isEqualTo(1);
        assertThat(result.breakAccuracy().get("UNEXPLAINED_FEE").precisionPercentage()).isZero();
        assertThat(result.breakConfusion())
                .containsEntry("AMOUNT_MISMATCH", Map.of("UNCLASSIFIED", 1))
                .containsEntry("MISSING_INTERNAL", Map.of("AMBIGUOUS", 1))
                .containsEntry("UNEXPECTED", Map.of("UNEXPLAINED_FEE", 1));
    }

    @Test
    void unknownBreakCategoryHasZeroAccuracy() {
        EvaluationResult result = EvaluationCalculator.calculate(
                Set.of(),
                Set.of(),
                Map.of("10", "AMBIGUOUS"),
                Map.of(),
                0,
                0);

        assertThat(result.breakAccuracy().get("AMBIGUOUS").percentage()).isEqualTo(0.0);
        assertThat(result.breakConfusion())
                .containsEntry("AMBIGUOUS", Map.of("UNCLASSIFIED", 1));
    }

    @Test
    void rendersDecimalMetricsConsistentlyAcrossLocales() {
        Locale previousLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            EvaluationResult result = EvaluationCalculator.calculate(
                    Set.of("line:1"),
                    Set.of("line:1", "other:9"),
                    Map.of("line", "DUPLICATE"),
                    Map.of("line", "DUPLICATE"),
                    10,
                    800);

            String report = EvalApp.render("default", 42, 100000, result);

            assertThat(report).contains("| Precision | 50.00% |");
            assertThat(report).contains("| DUPLICATE | 1 | 1 | 1 | 100.00% | 100.00% |");
            assertThat(report).contains("| Expected \\\\ Engine | DUPLICATE | UNCLASSIFIED |");
            assertThat(report).contains("| Throughput | 13 lines/sec |");
        } finally {
            Locale.setDefault(previousLocale);
        }
    }
}
