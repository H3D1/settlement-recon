package com.h3d1.recon.batch;

import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

public class ReconciliationItemWriter implements ItemWriter<ReconciliationItemProcessor.Result> {
    private final JdbcTemplate jdbc;

    public ReconciliationItemWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void write(Chunk<? extends ReconciliationItemProcessor.Result> chunk) {
        for (ReconciliationItemProcessor.Result result : chunk) {
            if (result.decision() != null) {
                var candidate = result.decision().candidate();
                jdbc.update(
                        "insert into match(statement_line_id,rule,score,explanation) values (?,?,?,?)",
                        result.line().id(),
                        result.decision().rule(),
                        candidate.score(),
                        candidate.explanation());
                Long matchId = jdbc.queryForObject(
                        "select id from match where statement_line_id=?",
                        Long.class,
                        result.line().id());
                List<Object[]> items = new ArrayList<>();
                for (Long txnId : candidate.txnIds()) {
                    items.add(new Object[]{matchId, txnId});
                }
                jdbc.batchUpdate(
                        "insert into match_item(match_id,internal_txn_id) values (?,?)",
                        items);
            } else {
                jdbc.update(
                        "insert into exception_case(statement_line_id,reason) values (?,?)",
                        result.line().id(),
                        result.exceptionReason());
            }
        }
    }
}
