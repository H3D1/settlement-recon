package com.h3d1.recon.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExceptionServiceTest {
    @Test
    void writeOffChangesStatusAndWritesAudit() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(any(String.class), any(org.springframework.jdbc.core.RowMapper.class), eq(7L)))
                .thenReturn(List.of(java.util.Map.of(
                        "status", "OPEN",
                        "reason", "MISSING_INTERNAL",
                        "statement_line_id", 11L)));
        ExceptionService service = new ExceptionService(jdbc, new ObjectMapper());

        var result = service.resolve(7L, new ExceptionService.ResolutionRequest(
                "WRITE_OFF", "Duplicate charge", List.of(), "analyst"));

        assertThat(result).containsEntry("status", "WRITTEN_OFF");
        verify(jdbc).update(eq("update exception_case set status=? where id=?"),
                eq("WRITTEN_OFF"), eq(7L));
        verify(jdbc).update(
                org.mockito.ArgumentMatchers.contains("insert into audit_event"),
                eq(7L),
                eq("WRITE_OFF"),
                any(String.class));
    }

    @Test
    void manualResolutionRequiresTransactionIds() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(any(String.class), any(org.springframework.jdbc.core.RowMapper.class), eq(7L)))
                .thenReturn(List.of(java.util.Map.of(
                        "status", "OPEN",
                        "reason", "MISSING_INTERNAL",
                        "statement_line_id", 11L)));
        ExceptionService service = new ExceptionService(jdbc, new ObjectMapper());

        assertThatThrownBy(() -> service.resolve(7L,
                new ExceptionService.ResolutionRequest(
                        "MATCH_MANUALLY", "Confirmed settlement", List.of(), "analyst")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("requires txn ids");
    }

    @Test
    void rejectsUnknownAction() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(any(String.class), any(org.springframework.jdbc.core.RowMapper.class), eq(7L)))
                .thenReturn(List.of(java.util.Map.of(
                        "status", "OPEN",
                        "reason", "MISSING_INTERNAL",
                        "statement_line_id", 11L)));
        ExceptionService service = new ExceptionService(jdbc, new ObjectMapper());

        assertThatThrownBy(() -> service.resolve(7L,
                new ExceptionService.ResolutionRequest(
                        "DELETE", "Not allowed", List.of(), "analyst")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("MATCH_MANUALLY");
    }
}
