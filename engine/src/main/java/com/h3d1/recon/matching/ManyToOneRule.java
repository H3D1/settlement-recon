package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

public class ManyToOneRule implements MatchRule {
    @Override public String name() { return "MANY_TO_ONE"; }

    @Override
    public List<Candidate> propose(StatementLine line, MatchContext ctx) {
        List<InternalTxn> pool = new ArrayList<>();
        for (InternalTxn txn : ctx.unmatched()) {
            if (ctx.claimed().contains(txn.id())) continue;
            long distance = ChronoUnit.DAYS.between(txn.bookedAt(), line.valueDate());
            boolean settlementMatch = line.settlementId() != null && line.settlementId().equals(txn.settlementId());
            boolean inWindow = txn.merchantId() == line.merchantHint()
                    && txn.currency().equals(line.currency())
                    && distance >= 0 && distance <= 4;
            if (settlementMatch || inWindow) pool.add(txn);
        }

        if (line.settlementId() != null) {
            List<InternalTxn> settlement = pool.stream()
                    .filter(t -> line.settlementId().equals(t.settlementId())).toList();
            if (settlement.size() > 1) {
                long gross = settlement.stream().mapToLong(InternalTxn::amount).sum();
                long fees = Math.round(Math.abs(gross) * 0.008) + 10;
                long net = gross < 0 ? gross + fees : gross - fees;
                if (Math.abs(net - line.amount()) <= 1)
                    return List.of(candidate(settlement, gross, fees, line.amount()));
            }
        }

        if (pool.size() > 30) return ambiguous("Candidate pool exceeds 30 transactions");

        long wholePoolNet = pool.stream().mapToLong(t -> ExactRule.net(t.amount())).sum();
        if (pool.size() > 1 && Math.abs(wholePoolNet - line.amount()) <= 1) {
            long gross = pool.stream().mapToLong(InternalTxn::amount).sum();
            long fees = gross - pool.stream().mapToLong(t -> ExactRule.net(t.amount())).sum();
            return List.of(candidate(pool, gross, fees, line.amount()));
        }

        List<List<InternalTxn>> valid = boundedSubsets(pool, line.amount());
        if (valid.size() == 1) {
            List<InternalTxn> subset = valid.get(0);
            long gross = subset.stream().mapToLong(InternalTxn::amount).sum();
            long net = subset.stream().mapToLong(t -> ExactRule.net(t.amount())).sum();
            long fees = gross - net;
            return List.of(candidate(subset, gross, fees, line.amount()));
        }
        if (valid.size() > 1) {
            return ambiguous("Several valid transaction subsets match the statement line");
        }
        return List.of();
    }

    private List<Candidate> ambiguous(String reason) {
        Candidate sentinel = new Candidate(List.of(), 0.0, reason);
        return List.of(sentinel, sentinel);
    }

    private List<List<InternalTxn>> boundedSubsets(List<InternalTxn> pool, long target) {
        List<List<InternalTxn>> valid = new ArrayList<>();
        int split = pool.size() / 2;
        List<InternalTxn> left = pool.subList(0, split);
        List<InternalTxn> right = pool.subList(split, pool.size());
        java.util.Map<Long, List<List<InternalTxn>>> leftSums =
                enumerateSubsets(left);
        java.util.Map<Long, List<List<InternalTxn>>> rightSums =
                enumerateSubsets(right);

        for (java.util.Map.Entry<Long, List<List<InternalTxn>>> leftEntry :
                leftSums.entrySet()) {
            long leftSum = leftEntry.getKey();
            for (long rightSum = target - 1 - leftSum;
                 rightSum <= target + 1 - leftSum;
                 rightSum++) {
                for (List<InternalTxn> rightSubset :
                        rightSums.getOrDefault(rightSum, List.of())) {
                    for (List<InternalTxn> leftSubset : leftEntry.getValue()) {
                        if (leftSubset.size() + rightSubset.size() < 2) continue;
                        List<InternalTxn> combined = new ArrayList<>(leftSubset);
                        combined.addAll(rightSubset);
                        if (!containsValid(valid, combined)) valid.add(combined);
                        if (valid.size() == 2) return valid;
                    }
                }
            }
        }
        return valid;
    }

    private java.util.Map<Long, List<List<InternalTxn>>> enumerateSubsets(
            List<InternalTxn> transactions) {
        java.util.Map<Long, List<List<InternalTxn>>> sums = new java.util.HashMap<>();
        for (int mask = 1; mask < (1 << transactions.size()); mask++) {
            List<InternalTxn> subset = new ArrayList<>();
            long net = 0;
            for (int i = 0; i < transactions.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    InternalTxn txn = transactions.get(i);
                    subset.add(txn);
                    net += ExactRule.net(txn.amount());
                }
            }
            List<List<InternalTxn>> existing =
                    sums.computeIfAbsent(net, key -> new ArrayList<>());
            if (existing.size() < 2) existing.add(subset);
        }
        return sums;
    }

    private boolean containsValid(List<List<InternalTxn>> valid,
                                  List<InternalTxn> candidate) {
        java.util.Set<Long> ids = candidate.stream()
                .map(InternalTxn::id)
                .collect(java.util.stream.Collectors.toSet());
        for (List<InternalTxn> existing : valid) {
            java.util.Set<Long> existingIds = existing.stream()
                    .map(InternalTxn::id)
                    .collect(java.util.stream.Collectors.toSet());
            if (existingIds.equals(ids)) return true;
        }
        return false;
    }

    private Candidate candidate(List<InternalTxn> subset, long gross, long fees, long lineAmount) {
        List<Long> ids = subset.stream().map(InternalTxn::id).toList();
        String explanation = subset.size() + " txns, gross " + gross + ", fees " + fees +
                ", net " + (gross - fees) + ", matches line " + lineAmount;
        return new Candidate(ids, 0.99, explanation);
    }
}
