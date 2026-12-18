package com.h3d1.recon.service;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import com.h3d1.recon.matching.ExactRule;

import java.util.List;

public final class ExceptionReasonClassifier {
    private ExceptionReasonClassifier() {
    }

    public static Classification classify(
            StatementLine line, List<InternalTxn> unmatched, int duplicateCount) {
        for (InternalTxn txn : unmatched) {
            if (txn.merchantId() == line.merchantHint()
                    && txn.currency().equals(line.currency())
                    && txn.referenceNorm().equals(line.referenceNorm())) {
                long difference = ExactRule.net(txn.amount()) - line.amount();
                if (Math.abs(difference) > 1) {
                    String reason = txn.amount() > 0 && difference > 1
                            ? "UNEXPLAINED_FEE"
                            : "AMOUNT_MISMATCH";
                    return new Classification(reason, txn.id());
                }
            }
        }
        if (duplicateCount > 1) {
            return new Classification("DUPLICATE", null);
        }
        return new Classification("MISSING_INTERNAL", null);
    }

    public record Classification(String reason, Long internalTxnId) {}
}
