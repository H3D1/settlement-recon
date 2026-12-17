package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ManyToOneRuleTest {
    @Test
    void matchesSettlementIdAndNetOfSeveralTransactions() {
        List<InternalTxn> txns = List.of(
                txn(1, "SET-1", 10000),
                txn(2, "SET-1", 20000),
                txn(3, "SET-1", 30000));
        long gross = txns.stream().mapToLong(InternalTxn::amount).sum();
        long net = txns.stream().mapToLong(t -> ExactRule.net(t.amount())).sum();

        List<Candidate> candidates = new ManyToOneRule().propose(
                line("SET-1", net), new MatchContext(txns, Set.of()));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).txnIds()).containsExactly(1L, 2L, 3L);
        assertThat(candidates.get(0).explanation()).contains("gross " + gross);
    }

    @Test
    void wholePoolWithoutSettlementIdMatchesNetTotal() {
        List<InternalTxn> txns = List.of(txn(1, null, 10000), txn(2, null, 20000));
        long net = txns.stream().mapToLong(t -> ExactRule.net(t.amount())).sum();

        List<Candidate> candidates = new ManyToOneRule().propose(
                line(null, net), new MatchContext(txns, Set.of()));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).txnIds()).containsExactly(1L, 2L);
    }

    @Test
    void boundedSubsetFindsUniqueCombination() {
        List<InternalTxn> txns = List.of(
                txn(1, null, 10000),
                txn(2, null, 15000),
                txn(3, null, 40000));
        long net = ExactRule.net(txns.get(0).amount()) + ExactRule.net(txns.get(1).amount());

        List<Candidate> candidates = new ManyToOneRule().propose(
                line(null, net), new MatchContext(txns, Set.of()));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).txnIds()).containsExactly(1L, 2L);
    }

    @Test
    void poolOverThirtyIsRejectedAsAmbiguous() {
        List<InternalTxn> txns = IntStream.rangeClosed(1, 31)
                .mapToObj(i -> txn(i, null, 10000))
                .toList();

        List<Candidate> candidates = new ManyToOneRule().propose(
                line(null, 310000), new MatchContext(txns, Set.of()));

        assertThat(candidates).hasSizeGreaterThan(1);
        assertThat(candidates.get(0).txnIds()).isEmpty();
    }

    private InternalTxn txn(long id, String settlementId, long amount) {
        return new InternalTxn(id, 42, "R" + id, "R" + id,
                amount, "USD", LocalDate.of(2026, 1, 1), "PAYMENT", settlementId);
    }

    private StatementLine line(String settlementId, long amount) {
        return new StatementLine(100, 1, 1, 42, "SETTLEMENT",
                "SETTLEMENT", amount, "USD",
                LocalDate.of(2026, 1, 2), settlementId);
    }
}
