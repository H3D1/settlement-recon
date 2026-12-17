package com.h3d1.recon.eval;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationCalculatorTest {
    @Test
    void calculatesPrecisionRecallAndAutoMatchRate() {
        EvaluationResult result = EvaluationCalculator.calculate(
                Set.of("10:1", "11:2", "12:3"),
                Set.of("10:1", "11:2", "99:99"),
                Map.of(),
                Map.of(),
                100,
                100);

        assertThat(result.truePositives()).isEqualTo(2);
        assertThat(result.falsePositives()).isEqualTo(1);
        assertThat(result.falseNegatives()).isEqualTo(1);
        assertThat(result.precision()).isEqualTo(2.0 / 3.0);
        assertThat(result.recall()).isEqualTo(2.0 / 3.0);
        assertThat(result.autoMatchRate()).isEqualTo(2.0 / 3.0);
        assertThat(result.throughputLinesPerSecond()).isEqualTo(1000.0);
    }

    @Test
    void calculatesPerBreakAccuracy() {
        EvaluationResult result = EvaluationCalculator.calculate(
                Set.of(),
                Set.of(),
                Map.of("10", "DUPLICATE", "11", "DUPLICATE", "12", "MISSING_INTERNAL"),
                Map.of("10", "DUPLICATE", "11", "MISSING_INTERNAL", "12", "MISSING_INTERNAL"),
                0,
                0);

        assertThat(result.breakAccuracy().get("DUPLICATE").correct()).isEqualTo(1);
        assertThat(result.breakAccuracy().get("DUPLICATE").total()).isEqualTo(2);
        assertThat(result.breakAccuracy().get("DUPLICATE").percentage()).isEqualTo(50.0);
        assertThat(result.breakAccuracy().get("MISSING_INTERNAL").percentage()).isEqualTo(100.0);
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
    }
}
