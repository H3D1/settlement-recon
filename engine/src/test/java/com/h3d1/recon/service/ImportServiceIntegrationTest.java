package com.h3d1.recon.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.BufferedWriter;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ImportServiceIntegrationTest {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    ImportService importService;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JobLauncher jobLauncher;

    @Autowired
    Job reconcileJob;

    @BeforeEach
    void cleanDatabase() {
        jdbc.update("delete from match_item");
        jdbc.update("delete from match");
        jdbc.update("delete from exception_case");
        jdbc.update("delete from rejected_row");
        jdbc.update("delete from statement_line");
        jdbc.update("delete from internal_txn");
        jdbc.update("delete from reconciliation_run");
        jdbc.update("delete from audit_event");
        jdbc.update("delete from import_file");
    }

    @Test
    void importIsIdempotentAndMalformedRowIsRejected() throws Exception {
        String csv = """
                id,merchant_id,reference,amount,currency,booked_at,kind,settlement_id
                1,42, P- 0001 ,10000,USD,2026-01-01,PAYMENT,
                not-an-id,42,BAD,9000,USD,2026-01-01,PAYMENT,
                """;
        MockMultipartFile file = new MockMultipartFile(
                "file", "transactions.csv", "text/csv", csv.getBytes());

        long first = importService.importFile(file, "INTERNAL");
        long second = importService.importFile(file, "INTERNAL");

        assertThat(second).isEqualTo(first);
        assertThat(jdbc.queryForObject("select count(*) from import_file", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from internal_txn", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from rejected_row", Integer.class)).isEqualTo(1);
    }

    @Test
    void repeatedBatchRunProducesNoDuplicateMatches() throws Exception {
        jdbc.update("delete from match_item");
        jdbc.update("delete from match");
        jdbc.update("delete from exception_case");
        jdbc.update("delete from statement_line");
        jdbc.update("delete from internal_txn");
        jdbc.update("delete from import_file");

        jdbc.update("insert into import_file(source,filename,sha256) values ('INTERNAL','internal.csv','" +
                "a".repeat(64) + "')");
        long internalId = jdbc.queryForObject(
                "select id from import_file where source='INTERNAL'",
                Long.class);
        jdbc.update("insert into import_file(source,filename,sha256) values ('BANK','bank.csv','" +
                "b".repeat(64) + "')");
        long bankId = jdbc.queryForObject(
                "select id from import_file where source='BANK'",
                Long.class);
        jdbc.update("""
                insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,file_id)
                values (1,42,'ABC','ABC',10000,'USD','2026-01-01','PAYMENT',?)
                """, internalId);
        jdbc.update("""
                insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date)
                values (1,?,1,'42','ABC','ABC',9910,'USD','2026-01-02')
                """, bankId);

        jobLauncher.run(reconcileJob, new JobParametersBuilder()
                .addLong("run.id", 1L)
                .addLong("importId", bankId)
                .toJobParameters());
        int firstMatchCount = jdbc.queryForObject("select count(*) from match", Integer.class);

        jobLauncher.run(reconcileJob, new JobParametersBuilder()
                .addLong("run.id", 2L)
                .addLong("importId", bankId)
                .toJobParameters());
        int secondMatchCount = jdbc.queryForObject("select count(*) from match", Integer.class);

        assertThat(firstMatchCount).isEqualTo(1);
        assertThat(secondMatchCount).isEqualTo(firstMatchCount);
    }

    @Test
    @Disabled("100k benchmark; evidence artifacts are already generated")
    void runThreeHundredThousandLineSyntheticScenarios() throws Exception {
        for (String scenario : java.util.List.of("low", "default", "high")) {
            cleanDatabase();
            Path scenarioDir = Path.of("..", "eval", "scenarios", scenario).normalize();
            byte[] internal = Files.readAllBytes(scenarioDir.resolve("internal.csv"));
            byte[] bank = Files.readAllBytes(scenarioDir.resolve("bank.csv"));

            MockMultipartFile internalFile = new MockMultipartFile(
                    "file", "internal.csv", "text/csv", internal);
            MockMultipartFile bankFile = new MockMultipartFile(
                    "file", "bank.csv", "text/csv", bank);
            long internalId = importService.importFile(internalFile, "INTERNAL");
            long bankId = importService.importFile(bankFile, "BANK");

            long started = System.nanoTime();
            jobLauncher.run(reconcileJob, new JobParametersBuilder()
                    .addLong("run.id", System.nanoTime())
                    .addLong("importId", bankId)
                    .toJobParameters());
            long elapsedMillis = (System.nanoTime() - started) / 1_000_000;
            int lineCount = jdbc.queryForObject(
                    "select count(*) from statement_line where file_id=?", Integer.class, bankId);

            Files.createDirectories(scenarioDir);
            try (BufferedWriter writer = Files.newBufferedWriter(scenarioDir.resolve("matches.csv"))) {
                writer.write("statement_line_id,internal_txn_id,actual_break\n");
                jdbc.query("""
                        select mi.internal_txn_id, m.statement_line_id
                        from match m
                        join match_item mi on mi.match_id=m.id
                        order by m.statement_line_id, mi.internal_txn_id
                        """, rs -> {
                    try {
                        writer.write(rs.getLong("statement_line_id") + "," +
                                rs.getLong("internal_txn_id") + ",\n");
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
                jdbc.query("""
                        select statement_line_id,reason
                        from exception_case
                        where statement_line_id is not null
                        order by statement_line_id
                        """, rs -> {
                    try {
                        writer.write(rs.getLong("statement_line_id") + ",," +
                                rs.getString("reason") + "\n");
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
                jdbc.query("""
                        select internal_txn_id,reason
                        from exception_case
                        where internal_txn_id is not null
                        order by internal_txn_id
                        """, rs -> {
                    try {
                        writer.write("," + rs.getLong("internal_txn_id") + "," +
                                rs.getString("reason") + "\n");
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }

            Files.writeString(
                    scenarioDir.resolve("runtime.txt"),
                    "statement_lines=" + lineCount + "\nelapsed_millis=" + elapsedMillis + "\n");
        }
    }
}
