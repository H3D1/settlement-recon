package com.h3d1.recon.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class ExceptionService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ExceptionService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Map<String, String> resolve(long exceptionId, ResolutionRequest request) {
        Map<String, Object> before = exceptionRow(exceptionId);
        String action = request.action();
        if (action == null) {
            throw new ResponseStatusException(BAD_REQUEST, "action is required");
        }
        action = action.toUpperCase();

        String afterStatus;
        switch (action) {
            case "MATCH_MANUALLY" -> afterStatus = resolveManually(exceptionId, before, request);
            case "WRITE_OFF" -> afterStatus = "WRITTEN_OFF";
            case "REJECT" -> afterStatus = "OPEN";
            default -> throw new ResponseStatusException(BAD_REQUEST,
                    "action must be MATCH_MANUALLY, WRITE_OFF, or REJECT");
        }

        jdbc.update("update exception_case set status=? where id=?", afterStatus, exceptionId);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("beforeStatus", before.get("status"));
        detail.put("afterStatus", afterStatus);
        detail.put("note", request.note() == null ? "" : request.note());
        detail.put("txnIds", request.txnIds() == null ? List.of() : request.txnIds());
        detail.put("reason", before.get("reason"));

        try {
            jdbc.update("""
                    insert into audit_event(entity,entity_id,action,actor,detail)
                    values ('exception_case',?,?,'API',?::jsonb)
                    """,
                    exceptionId,
                    action,
                    objectMapper.writeValueAsString(detail));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize exception audit event", e);
        }

        return Map.of("id", String.valueOf(exceptionId), "status", afterStatus);
    }

    private String resolveManually(long exceptionId,
                                   Map<String, Object> before,
                                   ResolutionRequest request) {
        Long statementLineId = (Long) before.get("statement_line_id");
        if (statementLineId == null) {
            throw new ResponseStatusException(BAD_REQUEST,
                    "MATCH_MANUALLY requires a statement line");
        }
        List<Long> txnIds = request.txnIds();
        if (txnIds == null || txnIds.isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST,
                    "MATCH_MANUALLY requires txn ids");
        }

        for (Long txnId : txnIds) {
            Integer count = jdbc.queryForObject(
                    "select count(*) from internal_txn where id=?",
                    Integer.class,
                    txnId);
            if (count == null || count == 0) {
                throw new ResponseStatusException(NOT_FOUND,
                        "internal transaction not found: " + txnId);
            }
        }

        jdbc.update("""
                insert into match(statement_line_id,rule,score,explanation)
                values (?, 'MANUAL', 1.0000, ?)
                """,
                statementLineId,
                "Manual resolution by " +
                        (request.actor() == null || request.actor().isBlank()
                                ? "API"
                                : request.actor().trim()) +
                        ": " +
                        (request.note() == null ? "" : request.note()));
        Long matchId = jdbc.queryForObject(
                "select id from match where statement_line_id=?",
                Long.class,
                statementLineId);

        List<Object[]> items = new ArrayList<>();
        for (Long txnId : txnIds) {
            items.add(new Object[]{matchId, txnId});
        }
        try {
            jdbc.batchUpdate(
                    "insert into match_item(match_id,internal_txn_id) values (?,?)",
                    items);
        } catch (RuntimeException e) {
            throw new ResponseStatusException(BAD_REQUEST,
                    "One or more transactions are already claimed", e);
        }
        return "RESOLVED";
    }

    private Map<String, Object> exceptionRow(long exceptionId) {
        List<Map<String, Object>> rows = jdbc.query("""
                        select id,statement_line_id,internal_txn_id,reason,status,opened_at
                        from exception_case
                        where id=?
                        """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    Long statementLineId = rs.getObject("statement_line_id", Long.class);
                    Long internalTxnId = rs.getObject("internal_txn_id", Long.class);
                    row.put("statement_line_id", statementLineId);
                    row.put("internal_txn_id", internalTxnId);
                    row.put("reason", rs.getString("reason"));
                    row.put("status", rs.getString("status"));
                    row.put("opened_at", rs.getTimestamp("opened_at"));
                    return row;
                },
                exceptionId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(NOT_FOUND,
                    "exception case not found: " + exceptionId);
        }
        return rows.get(0);
    }

    public record ResolutionRequest(
            String action,
            String note,
            List<Long> txnIds,
            String actor) {}
}
