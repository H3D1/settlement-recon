package com.h3d1.recon.service;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionReasonClassifierTest {
    @Test
    void classifiesAmountMismatchBeforeMissingInternal() {
        InternalTxn txn = txn(10000);
        StatementLine line = line("ABC", 9000);

        var classification = ExceptionReasonClassifier.classify(line, List.of(txn), 1);

        assertThat(classification.reason()).isEqualTo("UNEXPLAINED_FEE");
        assertThat(classification.internalTxnId()).isEqualTo(txn.id());
    }

    @Test
    void classifiesOverpaymentAgainstExpectedNetAsAmountMismatch() {
        var classification = ExceptionReasonClassifier.classify(
                line("ABC", 10000), List.of(txn(10000)), 1);

        assertThat(classification.reason()).isEqualTo("AMOUNT_MISMATCH");
        assertThat(classification.internalTxnId()).isEqualTo(1L);
    }

    @Test
    void classifiesDuplicateStatementLine() {
        StatementLine line = line("ABC", 9000);

        assertThat(ExceptionReasonClassifier.classify(
                line, List.of(), 2).reason()).isEqualTo("DUPLICATE");
    }

    @Test
    void classifiesUnmatchedStatementLineAsMissingInternal() {
        StatementLine line = line("ABC", 9000);

        var classification = ExceptionReasonClassifier.classify(line, List.of(), 1);

        assertThat(classification.reason()).isEqualTo("MISSING_INTERNAL");
        assertThat(classification.internalTxnId()).isNull();
    }

    private InternalTxn txn(long amount) {
        return new InternalTxn(1, 42, "ABC", "ABC",
                amount, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
    }

    private StatementLine line(String reference, long amount) {
        return new StatementLine(10, 1, 1, 42, reference, reference,
                amount, "USD", LocalDate.of(2026, 1, 2), null);
    }
}
