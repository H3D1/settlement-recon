package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ToleranceRuleTest {
    @Test
    void matchesWithinDateAndAmountTolerance() {
        InternalTxn txn = new InternalTxn(1, 42, "ABC", "ABC",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "DIFFERENT",
                "DIFFERENT", ExactRule.net(10000) + 1, "USD",
                LocalDate.of(2026, 1, 4), null);

        List<Candidate> candidates = new ToleranceRule().propose(
                line, new MatchContext(List.of(txn), Set.of()));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).score()).isLessThanOrEqualTo(1.0);
    }

    @Test
    void rejectsDateBeyondFourDays() {
        InternalTxn txn = new InternalTxn(1, 42, "ABC", "ABC",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "DIFFERENT",
                "DIFFERENT", ExactRule.net(10000), "USD",
                LocalDate.of(2026, 1, 6), null);

        assertThat(new ToleranceRule().propose(
                line, new MatchContext(List.of(txn), Set.of()))).isEmpty();
    }

    @Test
    void rejectsAmountOutsideOneMinorUnit() {
        InternalTxn txn = new InternalTxn(1, 42, "ABC", "ABC",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "DIFFERENT",
                "DIFFERENT", ExactRule.net(10000) + 2, "USD",
                LocalDate.of(2026, 1, 2), null);

        assertThat(new ToleranceRule().propose(
                line, new MatchContext(List.of(txn), Set.of()))).isEmpty();
    }
}
