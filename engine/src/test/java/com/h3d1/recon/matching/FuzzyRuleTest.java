package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FuzzyRuleTest {
    @Test
    void matchesDamagedReferenceWithAmountAndMerchant() {
        InternalTxn txn = new InternalTxn(1, 42, "P000000000001", "P000000000001",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "P00000000001",
                "P00000000001", ExactRule.net(10000), "USD",
                LocalDate.of(2026, 1, 2), null);

        List<Candidate> candidates = new FuzzyRule().propose(
                line, new MatchContext(List.of(txn), Set.of()));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).score()).isGreaterThanOrEqualTo(0.92);
    }

    @Test
    void referenceAloneIsNotEnough() {
        InternalTxn txn = new InternalTxn(1, 42, "P000000000001", "P000000000001",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "P000000000001",
                "P000000000001", 5000, "USD",
                LocalDate.of(2026, 1, 2), null);

        assertThat(new FuzzyRule().propose(
                line, new MatchContext(List.of(txn), Set.of()))).isEmpty();
    }

    @Test
    void multipleFuzzyCandidatesRemainAmbiguous() {
        InternalTxn first = new InternalTxn(1, 42, "P000000000001", "P000000000001",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        InternalTxn second = new InternalTxn(2, 42, "P000000000002", "P000000000002",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "P000000000000",
                "P000000000000", ExactRule.net(10000), "USD",
                LocalDate.of(2026, 1, 2), null);

        List<Candidate> candidates = new FuzzyRule().propose(
                line, new MatchContext(List.of(first, second), Set.of()));

        assertThat(candidates).hasSizeGreaterThanOrEqualTo(2);
    }
}
