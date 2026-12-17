package com.h3d1.recon.domain;

import java.time.LocalDate;

public record InternalTxn(long id, int merchantId, String reference, String referenceNorm, long amount,
                          String currency, LocalDate bookedAt, String kind, String settlementId) {}
