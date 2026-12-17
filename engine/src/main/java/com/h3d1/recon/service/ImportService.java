package com.h3d1.recon.service;

import com.h3d1.recon.matching.Normalization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.util.HexFormat;

@Service
public class ImportService {
    private final JdbcTemplate jdbc;

    public ImportService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public long importFile(MultipartFile file, String source) throws Exception {
        byte[] bytes = file.getBytes();
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        Long existing = jdbc.query("select id from import_file where sha256 = ?",
                rs -> rs.next() ? rs.getLong(1) : null, sha);
        if (existing != null) return existing;

        jdbc.update("insert into import_file(source,filename,sha256) values (?,?,?)",
                source, file.getOriginalFilename(), sha);
        Long fileId = jdbc.queryForObject("select id from import_file where sha256=?", Long.class, sha);

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new java.io.ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null) throw new IllegalArgumentException("Empty file");
            String[] columns = header.split(",", -1);
            int batchSize = 1000, lineNo = 0;
            String line;
            java.util.List<String[]> batch = new java.util.ArrayList<>(batchSize);
            while ((line = reader.readLine()) != null) {
                lineNo++;
                batch.add(line.split(",", -1));
                if (batch.size() == batchSize) {
                    insertBatch(source, fileId, batch);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) insertBatch(source, fileId, batch);
        }
        return fileId;
    }

    private void insertBatch(String source, long fileId, java.util.List<String[]> rows) {
        if ("INTERNAL".equalsIgnoreCase(source)) {
            jdbc.batchUpdate("""
                    insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,settlement_id,file_id)
                    values (?,?,?,?,?,?,?,?,?,?)
                    """, rows, rows.size(), (PreparedStatement ps, String[] r) -> {
                try {
                    if (r.length < 7) throw new IllegalArgumentException("Expected at least 7 columns");
                    ps.setLong(1, Long.parseLong(r[0].trim()));
                    ps.setInt(2, Integer.parseInt(r[1].trim()));
                    ps.setString(3, r[2].trim());
                    ps.setString(4, Normalization.normalize(r[2]));
                    ps.setLong(5, Long.parseLong(r[3].trim()));
                    ps.setString(6, r[4].trim().toUpperCase());
                    ps.setObject(7, LocalDate.parse(r[5].trim()));
                    ps.setString(8, r[6].trim().toUpperCase());
                    ps.setString(9, r.length > 7 && !r[7].isBlank() ? r[7].trim() : null);
                    ps.setLong(10, fileId);
                } catch (RuntimeException e) {
                    throw e;
                }
            });
        } else {
            jdbc.batchUpdate("""
                    insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date,settlement_id)
                    values (?,?,?,?,?,?,?,?,?,?)
                    """, rows, rows.size(), (PreparedStatement ps, String[] r) -> {
                ps.setLong(1, Long.parseLong(r[0].trim()));
                ps.setLong(2, fileId);
                long statementLineNo = Long.parseLong(r[1].trim());
                ps.setInt(3, statementLineNo == 0 ? 1 : (int) statementLineNo);
                ps.setString(4, r[2].trim());
                ps.setString(5, r[3].trim());
                ps.setString(6, Normalization.normalize(r[3]));
                ps.setLong(7, Long.parseLong(r[4].trim()));
                ps.setString(8, r[5].trim().toUpperCase());
                ps.setObject(9, LocalDate.parse(r[6].trim()));
                ps.setString(10, r.length > 7 && !r[7].isBlank() ? r[7].trim() : null);
            });
        }
    }
}
