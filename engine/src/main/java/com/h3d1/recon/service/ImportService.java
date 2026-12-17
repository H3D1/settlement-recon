package com.h3d1.recon.service;

import com.h3d1.recon.matching.Normalization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@Service
public class ImportService {
    private static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbc;

    public ImportService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long importFile(MultipartFile file, String source) throws Exception {
        if (!"INTERNAL".equalsIgnoreCase(source) && !"BANK".equalsIgnoreCase(source)) {
            throw new IllegalArgumentException("source must be INTERNAL or BANK");
        }

        Path temp = Files.createTempFile("settlement-recon-", ".csv");
        try {
            file.transferTo(temp);
            String sha256 = sha256(temp);

            Long existing = jdbc.query(
                    "select id from import_file where sha256 = ?",
                    rs -> rs.next() ? rs.getLong(1) : null,
                    sha256);
            if (existing != null) {
                return existing;
            }

            jdbc.update(
                    "insert into import_file(source,filename,sha256) values (?,?,?)",
                    source.toUpperCase(),
                    file.getOriginalFilename(),
                    sha256);
            Long fileId = jdbc.queryForObject(
                    "select id from import_file where sha256=?",
                    Long.class,
                    sha256);

            importRows(temp, fileId, source.toUpperCase());
            return fileId;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private void importRows(Path temp, long fileId, String source) throws Exception {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(Files.newInputStream(temp), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null) {
                throw new IllegalArgumentException("Empty file");
            }

            Map<String, Integer> columns = headerColumns(header);
            validateRequiredColumns(source, columns);

            List<RawRow> batch = new ArrayList<>(BATCH_SIZE);
            int lineNo = 0;
            String line;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                batch.add(new RawRow(lineNo + 1, line, parseCsvLine(line)));
                if (batch.size() == BATCH_SIZE) {
                    insertBatch(source, fileId, columns, batch);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) {
                insertBatch(source, fileId, columns, batch);
            }
        }
    }

    private Map<String, Integer> headerColumns(String header) {
        String[] values = parseCsvLine(header);
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < values.length; i++) {
            columns.put(values[i].trim().toLowerCase(), i);
        }
        return columns;
    }

    private void validateRequiredColumns(String source, Map<String, Integer> columns) {
        List<String> required = "INTERNAL".equals(source)
                ? List.of("id", "merchant_id", "reference", "amount", "currency", "booked_at", "kind")
                : List.of("id", "file_line", "merchant_hint", "reference_raw", "amount", "currency", "value_date");
        for (String name : required) {
            if (!columns.containsKey(name)) {
                throw new IllegalArgumentException("missing required column: " + name);
            }
        }
    }

    private String[] parseCsvLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                values.add(value.toString());
                value.setLength(0);
            } else {
                value.append(c);
            }
        }
        values.add(value.toString());
        return values.toArray(String[]::new);
    }

    private String value(RawRow row, Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        if (index == null || index >= row.values().length) {
            return "";
        }
        return row.values()[index].trim();
    }

    private void insertBatch(String source, long fileId,
                             Map<String, Integer> columns, List<RawRow> rows) {
        List<Object[]> valid = new ArrayList<>();
        List<Object[]> rejected = new ArrayList<>();

        for (RawRow row : rows) {
            try {
                if ("INTERNAL".equals(source)) {
                    valid.add(parseInternalRow(row, columns, fileId));
                } else {
                    valid.add(parseBankRow(row, columns, fileId));
                }
            } catch (RuntimeException e) {
                rejected.add(new Object[]{
                        fileId,
                        source,
                        row.lineNo(),
                        row.rawLine(),
                        e.getMessage()
                });
            }
        }

        if ("INTERNAL".equals(source) && !valid.isEmpty()) {
            jdbc.batchUpdate("""
                    insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,settlement_id,file_id)
                    values (?,?,?,?,?,?,?,?,?,?)
                    """, valid);
        } else if (!valid.isEmpty()) {
            jdbc.batchUpdate("""
                    insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date,settlement_id)
                    values (?,?,?,?,?,?,?,?,?,?)
                    """, valid);
        }

        if (!rejected.isEmpty()) {
            jdbc.batchUpdate("""
                    insert into rejected_row(file_id,source,line_no,raw_line,reason)
                    values (?,?,?,?,?)
                    """, rejected);
        }
    }

    private Object[] parseInternalRow(RawRow row, Map<String, Integer> columns, long fileId) {
        long id = Long.parseLong(value(row, columns, "id"));
        int merchantId = Integer.parseInt(value(row, columns, "merchant_id"));
        String reference = value(row, columns, "reference");
        if (reference.isBlank()) {
            throw new IllegalArgumentException("missing reference");
        }
        long amount = Long.parseLong(value(row, columns, "amount"));
        String currency = requireCurrency(value(row, columns, "currency"));
        LocalDate bookedAt = LocalDate.parse(value(row, columns, "booked_at"));
        String kind = value(row, columns, "kind").toUpperCase();
        if (!kind.matches("PAYMENT|REFUND|CHARGEBACK")) {
            throw new IllegalArgumentException("invalid kind");
        }
        String settlement = value(row, columns, "settlement_id");

        return new Object[]{
                id,
                merchantId,
                reference,
                Normalization.normalize(reference),
                amount,
                currency,
                bookedAt,
                kind,
                settlement.isBlank() ? null : settlement,
                fileId
        };
    }

    private Object[] parseBankRow(RawRow row, Map<String, Integer> columns, long fileId) {
        long id = Long.parseLong(value(row, columns, "id"));
        int lineNo = Integer.parseInt(value(row, columns, "file_line"));
        String merchantHint = value(row, columns, "merchant_hint");
        String reference = value(row, columns, "reference_raw");
        long amount = Long.parseLong(value(row, columns, "amount"));
        String currency = requireCurrency(value(row, columns, "currency"));
        LocalDate valueDate = LocalDate.parse(value(row, columns, "value_date"));
        String settlement = value(row, columns, "settlement_id");

        return new Object[]{
                id,
                fileId,
                lineNo,
                merchantHint,
                reference,
                Normalization.normalize(reference),
                amount,
                currency,
                valueDate,
                settlement.isBlank() ? null : settlement
        };
    }

    private String requireCurrency(String value) {
        String currency = value.toUpperCase();
        if (!currency.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("invalid currency");
        }
        return currency;
    }

    private record RawRow(int lineNo, String rawLine, String[] values) {}
}
