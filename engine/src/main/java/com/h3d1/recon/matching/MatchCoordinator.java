package com.h3d1.recon.matching;

import com.h3d1.recon.domain.StatementLine;
import java.util.List;

public class MatchCoordinator {
    private final List<MatchRule> rules = List.of(new ExactRule(), new ToleranceRule(), new ManyToOneRule(), new FuzzyRule());

    public MatchDecision reconcile(StatementLine line, MatchContext ctx) {
        for (MatchRule rule : rules) {
            List<Candidate> candidates = rule.propose(line, ctx);
            if (candidates.size() == 1) {
                return new MatchDecision(rule.name(), candidates.get(0), false);
            }
            if (candidates.size() > 1) {
                return new MatchDecision(rule.name(), null, true);
            }
        }
        return new MatchDecision(null, null, false);
    }

    public record MatchDecision(String rule, Candidate candidate, boolean ambiguous) {}
}
