package com.h3d1.recon.batch;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import com.h3d1.recon.matching.MatchContext;
import com.h3d1.recon.matching.MatchCoordinator;
import com.h3d1.recon.matching.MatchCoordinator.MatchDecision;
import org.springframework.batch.item.ItemProcessor;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ReconciliationItemProcessor
        implements ItemProcessor<StatementLine, ReconciliationItemProcessor.Result> {
    private final List<InternalTxn> unmatched;
    private final Set<Long> claimed = new HashSet<>();
    private final MatchCoordinator coordinator = new MatchCoordinator();

    public ReconciliationItemProcessor(List<InternalTxn> unmatched) {
        this.unmatched = unmatched;
    }

    @Override
    public Result process(StatementLine line) {
        MatchDecision decision = coordinator.reconcile(
                line, new MatchContext(unmatched, claimed));
        if (decision.ambiguous()) {
            return new Result(line, null, "AMBIGUOUS");
        }
        if (decision.candidate() != null) {
            claimed.addAll(decision.candidate().txnIds());
            return new Result(line, decision, null);
        }
        return new Result(line, null, "MISSING_INTERNAL");
    }

    public record Result(StatementLine line, MatchDecision decision, String exceptionReason) {}
}
