package com.h3d1.recon.matching;

import com.h3d1.recon.domain.InternalTxn;

import java.util.List;

public record MatchContext(List<InternalTxn> unmatched, java.util.Set<Long> claimed) {}
