package com.h3d1.recon.service;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import com.h3d1.recon.matching.MatchCoordinator;
import com.h3d1.recon.matching.MatchContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Service
public class ReconciliationService {
    private final JdbcTemplate jdbc;
    private final MatchCoordinator coordinator = new MatchCoordinator();

    public ReconciliationService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public long reconcile(long importId) {
        jdbc.update("insert into reconciliation_run(import_id,status) values (?, 'RUNNING')", importId);
        long runId = jdbc.queryForObject("select id from reconciliation_run where import_id=? order by id desc limit 1", Long.class, importId);
        long started = System.nanoTime();

        List<InternalTxn> unmatched = jdbc.query("""
                select t.id,t.merchant_id,t.reference,t.reference_norm,t.amount,t.currency,t.booked_at,t.kind,t.settlement_id
                from internal_txn t
                """, (rs,n) -> new InternalTxn(
                        rs.getLong("id"), rs.getInt("merchant_id"), rs.getString("reference"),
                        rs.getString("reference_norm"), rs.getLong("amount"), rs.getString("currency"),
                        rs.getDate("booked_at").toLocalDate(), rs.getString("kind"), rs.getString("settlement_id")));
        Set<Long> claimed = new HashSet<>();
        List<StatementLine> lines = jdbc.query("""
                select s.id,s.file_id,s.line_no,s.merchant_hint,s.reference_raw,s.reference_norm,s.amount,s.currency,s.value_date,s.settlement_id
                from statement_line s
                where s.file_id=(select id from import_file where id=?)
                order by s.id
                """, (rs,n) -> new StatementLine(
                        rs.getLong("id"), rs.getLong("file_id"), rs.getInt("line_no"),
                        rs.getString("merchant_hint") == null ? 0 : Integer.parseInt(rs.getString("merchant_hint").replaceAll("\\D","")),
                        rs.getString("reference_raw"), rs.getString("reference_norm"), rs.getLong("amount"),
                        rs.getString("currency"), rs.getDate("value_date").toLocalDate(), rs.getString("settlement_id")),
                importId);

        int matchCount = 0, exceptionCount = 0;
        for (StatementLine line : lines) {
            MatchCoordinator.MatchDecision decision = coordinator.reconcile(line, new MatchContext(unmatched, claimed));
            if (decision.ambiguous()) {
                jdbc.update("insert into exception_case(statement_line_id,reason) values (?, 'AMBIGUOUS')", line.id());
                exceptionCount++;
            } else if (decision.candidate() != null) {
                claimed.addAll(decision.candidate().txnIds());
                jdbc.update("insert into match(statement_line_id,rule,score,explanation) values (?,?,?,?)",
                        line.id(), decision.rule(), decision.candidate().score(), decision.candidate().explanation());
                Long matchId = jdbc.queryForObject("select id from match where statement_line_id=? order by id desc limit 1", Long.class, line.id());
                jdbc.batchUpdate("insert into match_item(match_id,internal_txn_id) values (?,?)",
                        decision.candidate().txnIds(), decision.candidate().txnIds().size(),
                        (ps, txnId) -> { ps.setLong(1, matchId); ps.setLong(2, txnId); });
                matchCount++;
            } else {
                String reason = determineLineReason(line, unmatched);
                jdbc.update("insert into exception_case(statement_line_id,reason) values (?,?)", line.id(), reason);
                exceptionCount++;
            }
        }
        for (InternalTxn txn : unmatched) {
            if (!claimed.contains(txn.id())) {
                jdbc.update("insert into exception_case(internal_txn_id,reason) values (?, 'MISSING_IN_BANK')", txn.id());
                exceptionCount++;
            }
        }
        jdbc.update("""
                update reconciliation_run set status='COMPLETED',finished_at=?,statement_lines=?,matches=?,exceptions=? where id=?
                """, Timestamp.from(Instant.now()), lines.size(), matchCount, exceptionCount, runId);
        return runId;
    }

    private String determineLineReason(StatementLine line, List<InternalTxn> unmatched) {
        int duplicateCount = jdbc.queryForObject(
                "select count(*) from statement_line where reference_norm=? and amount=? and currency=?",
                Integer.class, line.referenceNorm(), line.amount(), line.currency());
        return ExceptionReasonClassifier.classify(line, unmatched, duplicateCount).reason();
    }

    public Map<String,Object> status(long runId) {
        return jdbc.queryForMap("""
                select r.*, f.sha256 from reconciliation_run r
                join import_file f on f.id=r.import_id
                where r.id=?
                """, runId);
    }
}
