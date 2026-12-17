package com.h3d1.recon.domain;

import java.time.LocalDate;

public record StatementLine(long id, long fileId, int lineNo, int merchantHint, String referenceRaw,
                            String referenceNorm, long amount, String currency, LocalDate valueDate,
                            String settlementId) {}
