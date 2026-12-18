package com.h3d1.recon.batch;

import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ReconciliationItemWriter implements ItemWriter<ReconciliationItemProcessor.Result> {
    private static final int MAX_ROWS_PER_INSERT = 10_000;

    private final JdbcTemplate jdbc;

    public ReconciliationItemWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void write(Chunk<? extends ReconciliationItemProcessor.Result> chunk) {
        List<ReconciliationItemProcessor.Result> matches = new ArrayList<>();
        List<Object[]> exceptions = new ArrayList<>();
        for (ReconciliationItemProcessor.Result result : chunk) {
            if (result.decision() != null) {
                matches.add(result);
            } else {
                exceptions.add(new Object[]{
                        result.line().id(),
                        result.exceptionInternalTxnId(),
                        result.exceptionReason()});
            }
        }

        Map<Long, Long> matchIds = insertMatches(matches);
        insertMatchItems(matches, matchIds);
        insertExceptions(exceptions);
    }

    private Map<Long, Long> insertMatches(
            List<ReconciliationItemProcessor.Result> matches) {
        Map<Long, Long> matchIds = new HashMap<>();
        if (matches.isEmpty()) return matchIds;

        String placeholders = String.join(",", java.util.Collections.nCopies(matches.size(), "(?,?,?,?)"));
        String sql = """
                insert into match(statement_line_id,rule,score,explanation)
                values %s
                returning id, statement_line_id
                """.formatted(placeholders);
        Object[] parameters = new Object[matches.size() * 4];
        int parameter = 0;
        for (ReconciliationItemProcessor.Result result : matches) {
            var candidate = result.decision().candidate();
            parameters[parameter++] = result.line().id();
            parameters[parameter++] = result.decision().rule();
            parameters[parameter++] = candidate.score();
            parameters[parameter++] = candidate.explanation();
        }
        jdbc.query(sql, (RowCallbackHandler) rs -> matchIds.put(
                rs.getLong("statement_line_id"),
                rs.getLong("id")), parameters);
        return matchIds;
    }

    private void insertMatchItems(
            List<ReconciliationItemProcessor.Result> matches,
            Map<Long, Long> matchIds) {
        List<Object[]> items = new ArrayList<>();
        for (ReconciliationItemProcessor.Result result : matches) {
            Long matchId = matchIds.get(result.line().id());
            if (matchId == null) {
                throw new IllegalStateException(
                        "Database did not return a match id for statement line " + result.line().id());
            }
            for (Long txnId : result.decision().candidate().txnIds()) {
                items.add(new Object[]{matchId, txnId});
            }
        }
        insertRows(
                "insert into match_item(match_id,internal_txn_id) values ",
                items,
                2);
    }

    private void insertExceptions(List<Object[]> exceptions) {
        insertRows(
                "insert into exception_case(statement_line_id,internal_txn_id,reason) values ",
                exceptions,
                3);
    }

    private void insertRows(String sqlPrefix, List<Object[]> rows, int columnCount) {
        for (int start = 0; start < rows.size(); start += MAX_ROWS_PER_INSERT) {
            int end = Math.min(start + MAX_ROWS_PER_INSERT, rows.size());
            int rowCount = end - start;
            String rowPlaceholders = "(" + String.join(
                    ",", java.util.Collections.nCopies(columnCount, "?")) + ")";
            String placeholders = String.join(
                    ",", java.util.Collections.nCopies(rowCount, rowPlaceholders));
            Object[] parameters = new Object[rowCount * columnCount];
            int parameter = 0;
            for (int row = start; row < end; row++) {
                for (Object value : rows.get(row)) {
                    parameters[parameter++] = value;
                }
            }
            jdbc.update(sqlPrefix + placeholders, parameters);
        }
    }
}
