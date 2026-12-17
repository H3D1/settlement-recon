package com.h3d1.recon.batch;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RestartSafetyTest {
    @Test
    void replayingAStatementLineDoesNotReclaimATransaction() {
        InternalTxn txn = new InternalTxn(
                1,
                42,
                "ABC",
                "ABC",
                10000,
                "USD",
                LocalDate.of(2026, 1, 1),
                "PAYMENT",
                null);
        StatementLine line = new StatementLine(
                10,
                1,
                1,
                42,
                "ABC",
                "ABC",
                9910,
                "USD",
                LocalDate.of(2026, 1, 2),
                null);
        ReconciliationItemProcessor processor =
                new ReconciliationItemProcessor(List.of(txn), Set.of());

        ReconciliationItemProcessor.Result first = processor.process(line);
        ReconciliationItemProcessor.Result replay = processor.process(line);

        assertThat(first.decision()).isNotNull();
        assertThat(first.decision().candidate().txnIds()).containsExactly(1L);
        assertThat(replay.decision()).isNull();
        assertThat(replay.exceptionReason()).isEqualTo("MISSING_INTERNAL");
    }

    @Test
    void claimedTransactionCannotBeUsedByLaterStatementLines() {
        InternalTxn txn = new InternalTxn(
                1,
                42,
                "ABC",
                "ABC",
                10000,
                "USD",
                LocalDate.of(2026, 1, 1),
                "PAYMENT",
                null);
        StatementLine firstLine = new StatementLine(
                10, 1, 1, 42, "ABC", "ABC", 9910,
                "USD", LocalDate.of(2026, 1, 2), null);
        StatementLine secondLine = new StatementLine(
                11, 1, 2, 42, "ABC", "ABC", 9910,
                "USD", LocalDate.of(2026, 1, 2), null);
        ReconciliationItemProcessor processor =
                new ReconciliationItemProcessor(List.of(txn), Set.of());

        ReconciliationItemProcessor.Result first = processor.process(firstLine);
        ReconciliationItemProcessor.Result second = processor.process(secondLine);

        assertThat(first.decision()).isNotNull();
        assertThat(second.decision()).isNull();
    }
}
