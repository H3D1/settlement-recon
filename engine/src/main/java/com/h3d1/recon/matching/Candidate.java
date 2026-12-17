package com.h3d1.recon.matching;

import java.util.List;

public record Candidate(List<Long> txnIds, double score, String explanation) {}
