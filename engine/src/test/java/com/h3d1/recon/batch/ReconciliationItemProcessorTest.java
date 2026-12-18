package com.h3d1.recon.batch;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ReconciliationItemProcessorTest {
    @Test
    void classifiesUnmatchedSameReferenceWithDifferentNetAmount() {
        ReconciliationItemProcessor processor =
                new ReconciliationItemProcessor(List.of(txn(1, 42, "USD", "ABC", 10000)), Set.of());

        ReconciliationItemProcessor.Result result = processor.process(line(42, "USD", "ABC", 10000));

        assertThat(result.exceptionReason()).isEqualTo("AMOUNT_MISMATCH");
        assertThat(result.exceptionInternalTxnId()).isEqualTo(1L);
    }

    @Test
    void linksAnUnexplainedFeeExceptionToTheRelatedInternalTransaction() {
        ReconciliationItemProcessor processor =
                new ReconciliationItemProcessor(List.of(txn(1, 42, "USD", "ABC", 10000)), Set.of());

        ReconciliationItemProcessor.Result result = processor.process(line(42, "USD", "ABC", 9885));

        assertThat(result.decision()).isNull();
        assertThat(result.exceptionReason()).isEqualTo("UNEXPLAINED_FEE");
        assertThat(result.exceptionInternalTxnId()).isEqualTo(1L);
    }

    @Test
    void classifiesDuplicateStatementLineWhenNoCandidateMatches() {
        ReconciliationItemProcessor processor =
                new ReconciliationItemProcessor(List.of(), Set.of(10L));

        ReconciliationItemProcessor.Result result = processor.process(line(42, "USD", "ABC", 9000));

        assertThat(result.exceptionReason()).isEqualTo("DUPLICATE");
        assertThat(result.exceptionInternalTxnId()).isNull();
    }

    @Test
    void doesNotCallSameReferenceInAnotherCurrencyAnAmountMismatch() {
        ReconciliationItemProcessor processor =
                new ReconciliationItemProcessor(List.of(txn(1, 42, "EUR", "ABC", 10000)), Set.of());

        ReconciliationItemProcessor.Result result = processor.process(line(42, "USD", "ABC", 9000));

        assertThat(result.exceptionReason()).isEqualTo("MISSING_INTERNAL");
    }

    @Test
    void duplicateDoesNotClaimAnOtherwiseMatchingTransaction() {
        ReconciliationItemProcessor processor =
                new ReconciliationItemProcessor(
                        List.of(txn(1, 42, "USD", "ABC", 10000)), Set.of(10L));

        ReconciliationItemProcessor.Result result = processor.process(line(42, "USD", "ABC", 9910));

        assertThat(result.decision()).isNull();
        assertThat(result.exceptionReason()).isEqualTo("DUPLICATE");
    }

    private InternalTxn txn(long id, int merchantId, String currency, String reference, long amount) {
        return new InternalTxn(id, merchantId, reference, reference,
                amount, currency, LocalDate.of(2026, 1, 1), "PAYMENT", null);
    }

    private StatementLine line(int merchantId, String currency, String reference, long amount) {
        return new StatementLine(10, 2, 1, merchantId, reference, reference,
                amount, currency, LocalDate.of(2026, 1, 2), null);
    }
}
