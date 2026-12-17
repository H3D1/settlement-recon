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

        jdbc.update("insert into import_file(source,filename,sha256) values ('BANK','batch.csv','" +
                "a".repeat(64) + "')");
        long fileId = jdbc.queryForObject("select id from import_file order by id desc limit 1", Long.class);
        jdbc.update("""
                insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,file_id)
                values (1,42,'ABC','ABC',10000,'USD','2026-01-01','PAYMENT',?)
                """, fileId);
        jdbc.update("""
                insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date)
                values (1,?,1,'42','ABC','ABC',9920,'USD','2026-01-02')
                """, fileId);

        jobLauncher.run(reconcileJob, new JobParametersBuilder()
                .addLong("run.id", 1L)
                .addLong("importId", fileId)
                .toJobParameters());
        int firstMatchCount = jdbc.queryForObject("select count(*) from match", Integer.class);

        jobLauncher.run(reconcileJob, new JobParametersBuilder()
                .addLong("run.id", 2L)
                .addLong("importId", fileId)
                .toJobParameters());
        int secondMatchCount = jdbc.queryForObject("select count(*) from match", Integer.class);

        assertThat(firstMatchCount).isEqualTo(1);
        assertThat(secondMatchCount).isEqualTo(firstMatchCount);
    }
}
