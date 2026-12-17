package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

public class ToleranceRule implements MatchRule {
    @Override public String name() { return "TOLERANCE"; }

    @Override
    public List<Candidate> propose(StatementLine line, MatchContext ctx) {
        List<InternalTxn> matches = new ArrayList<>();
        for (InternalTxn txn : ctx.unmatched()) {
            if (ctx.claimed().contains(txn.id())) continue;
            long distance = ChronoUnit.DAYS.between(txn.bookedAt(), line.valueDate());
            if (txn.merchantId() == line.merchantHint()
                    && txn.currency().equals(line.currency())
                    && distance >= 0 && distance <= 4
                    && Math.abs(ExactRule.net(txn.amount()) - line.amount()) <= 1) matches.add(txn);
        }
        if (matches.size() == 1) {
            InternalTxn txn = matches.get(0);
            long distance = ChronoUnit.DAYS.between(txn.bookedAt(), line.valueDate());
            return List.of(new Candidate(List.of(txn.id()), 1.0 - distance * 0.02,
                    "Amount within tolerance and value date " + distance + " days after booking"));
        }
        if (matches.size() > 1) {
            return matches.stream()
                    .map(txn -> new Candidate(List.of(txn.id()),
                            0.98 - ChronoUnit.DAYS.between(txn.bookedAt(), line.valueDate()) * 0.02,
                            "Amount within tolerance and value date within 4 days"))
                    .toList();
        }
        return List.of();
    }
}
