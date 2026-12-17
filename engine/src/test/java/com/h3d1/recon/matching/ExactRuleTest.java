package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ExactRuleTest {
    @Test
    void exactMatchRequiresAllIdentityFields() {
        InternalTxn txn = new InternalTxn(1, 42, "P42M000000000001", "P42M000000000001",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", "1");
        StatementLine line = new StatementLine(10, 1, 1, 42, "P42M000000000001",
                "P42M000000000001", ExactRule.net(10000), "USD", LocalDate.of(2026, 1, 2), "1");
        List<Candidate> candidates = new ExactRule().propose(line, new MatchContext(List.of(txn), Set.of()));
        assertThat(candidates).hasSize(1);
    }

    @Test
    void nearMissDifferentAmountDoesNotMatch() {
        InternalTxn txn = new InternalTxn(1, 42, "ABC", "ABC",
                10000, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", null);
        StatementLine line = new StatementLine(10, 1, 1, 42, "ABC", "ABC",
                9000, "USD", LocalDate.of(2026, 1, 2), null);
        assertThat(new ExactRule().propose(line, new MatchContext(List.of(txn), Set.of()))).isEmpty();
    }
}
