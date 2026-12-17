package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MatchCoordinatorTest {
    @Test
    void exactRuleWinsBeforeToleranceAndFuzzy() {
        InternalTxn txn = new InternalTxn(1, 42, "ABC", "ABC",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "ABC",
                "ABC", ExactRule.net(10000), "USD",
                LocalDate.of(2026, 1, 2), null);

        MatchCoordinator.MatchDecision decision = new MatchCoordinator().reconcile(
                line, new MatchContext(List.of(txn), Set.of()));

        assertThat(decision.rule()).isEqualTo("EXACT");
        assertThat(decision.ambiguous()).isFalse();
    }

    @Test
    void duplicateCandidatesAreNeverGuessed() {
        InternalTxn first = new InternalTxn(1, 42, "ABC", "ABC",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        InternalTxn second = new InternalTxn(2, 42, "ABC", "ABC",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "ABC",
                "ABC", ExactRule.net(10000), "USD",
                LocalDate.of(2026, 1, 2), null);

        MatchCoordinator.MatchDecision decision = new MatchCoordinator().reconcile(
                line, new MatchContext(List.of(first, second), Set.of()));

        assertThat(decision.ambiguous()).isTrue();
        assertThat(decision.candidate()).isNull();
    }
}
