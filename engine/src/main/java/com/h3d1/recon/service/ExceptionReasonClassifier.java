package com.h3d1.recon.service;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import com.h3d1.recon.matching.ExactRule;

import java.util.List;

public final class ExceptionReasonClassifier {
    private ExceptionReasonClassifier() {
    }

    public static String classify(StatementLine line, List<InternalTxn> unmatched, int duplicateCount) {
        for (InternalTxn txn : unmatched) {
            if (txn.merchantId() == line.merchantHint()
                    && txn.currency().equals(line.currency())
                    && txn.referenceNorm().equals(line.referenceNorm())
                    && Math.abs(ExactRule.net(txn.amount()) - line.amount()) > 1) {
                return "AMOUNT_MISMATCH";
            }
        }
        if (duplicateCount > 1) {
            return "DUPLICATE";
        }
        return "MISSING_INTERNAL";
    }
}
