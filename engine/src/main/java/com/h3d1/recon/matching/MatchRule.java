package com.h3d1.recon.matching;

import com.h3d1.recon.domain.StatementLine;

import java.util.List;

public interface MatchRule {
    String name();
    List<Candidate> propose(StatementLine line, MatchContext ctx);
}
