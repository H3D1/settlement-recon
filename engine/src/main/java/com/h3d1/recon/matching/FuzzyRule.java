package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;

import java.util.ArrayList;
import java.util.List;

public class FuzzyRule implements MatchRule {
    @Override public String name() { return "FUZZY"; }

    @Override
    public List<Candidate> propose(StatementLine line, MatchContext ctx) {
        List<Candidate> matches = new ArrayList<>();
        for (InternalTxn txn : ctx.unmatched()) {
            if (ctx.claimed().contains(txn.id())) continue;
            double similarity = Normalization.jaroWinkler(txn.referenceNorm(), line.referenceNorm());
            if (txn.merchantId() == line.merchantHint()
                    && txn.currency().equals(line.currency())
                    && similarity >= 0.92
                    && Math.abs(ExactRule.net(txn.amount()) - line.amount()) <= 1) {
                matches.add(new Candidate(List.of(txn.id()), similarity,
                        "Fuzzy reference similarity " + String.format("%.4f", similarity) + " plus amount/merchant match"));
            }
        }
        if (matches.size() == 1) return matches;
        if (matches.size() > 1) return matches;
        return List.of();
    }
}
