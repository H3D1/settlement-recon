package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;

import java.util.ArrayList;
import java.util.List;

public class ExactRule implements MatchRule {
    @Override public String name() { return "EXACT"; }

    @Override
    public List<Candidate> propose(StatementLine line, MatchContext ctx) {
        List<Long> matches = new ArrayList<>();
        for (InternalTxn txn : ctx.unmatched()) {
            if (ctx.claimed().contains(txn.id())) continue;
            long expectedNet = net(txn.amount());
            if (txn.merchantId() == line.merchantHint()
                    && txn.currency().equals(line.currency())
                    && txn.referenceNorm().equals(line.referenceNorm())
                    && Math.abs(expectedNet - line.amount()) <= 1) matches.add(txn.id());
        }
        if (matches.size() == 1) {
            return List.of(new Candidate(matches, 1.0, "EXACT reference, merchant, currency and net amount"));
        }
        if (matches.size() > 1) {
            return matches.stream()
                    .map(txnId -> new Candidate(List.of(txnId), 1.0,
                            "EXACT reference, merchant, currency and net amount"))
                    .toList();
        }
        return List.of();
    }

    public static long net(long gross) {
        long absoluteFee = Math.round(Math.abs(gross) * 0.008) + 10;
        return gross < 0 ? gross + absoluteFee : gross - absoluteFee;
    }
}
