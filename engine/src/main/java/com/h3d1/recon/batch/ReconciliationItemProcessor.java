package com.h3d1.recon.batch;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import com.h3d1.recon.matching.MatchContext;
import com.h3d1.recon.matching.MatchCoordinator;
import com.h3d1.recon.matching.MatchCoordinator.MatchDecision;
import com.h3d1.recon.service.ExceptionReasonClassifier;
import org.springframework.batch.item.ItemProcessor;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ReconciliationItemProcessor
        implements ItemProcessor<StatementLine, ReconciliationItemProcessor.Result> {
    private final List<InternalTxn> unmatched;
    private final Set<Long> duplicateLineIds;
    private final Set<Long> claimed = new HashSet<>();
    private final MatchCoordinator coordinator = new MatchCoordinator();

    public ReconciliationItemProcessor(
            List<InternalTxn> unmatched,
            Set<Long> duplicateLineIds) {
        this.unmatched = unmatched;
        this.duplicateLineIds = duplicateLineIds;
    }

    @Override
    public Result process(StatementLine line) {
        if (duplicateLineIds.contains(line.id())) {
            return new Result(line, null, "DUPLICATE", null);
        }
        MatchDecision decision = coordinator.reconcile(
                line, new MatchContext(unmatched, claimed));
        if (decision.ambiguous()) {
            return new Result(line, null, "AMBIGUOUS", null);
        }
        if (decision.candidate() != null) {
            claimed.addAll(decision.candidate().txnIds());
            return new Result(line, decision, null, null);
        }
        List<InternalTxn> available = unmatched.stream()
                .filter(txn -> !claimed.contains(txn.id()))
                .toList();
        ExceptionReasonClassifier.Classification classification =
                ExceptionReasonClassifier.classify(line, available, 1);
        return new Result(
                line,
                null,
                classification.reason(),
                classification.internalTxnId());
    }

    public record Result(
            StatementLine line,
            MatchDecision decision,
            String exceptionReason,
            Long exceptionInternalTxnId) {}
}
