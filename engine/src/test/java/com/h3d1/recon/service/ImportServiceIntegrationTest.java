package com.h3d1.recon.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobInstance;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.explore.JobExplorer;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import com.h3d1.recon.api.ReconController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.h3d1.recon.matching.ExactRule;

@SpringBootTest
@AutoConfigureMockMvc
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

    @Autowired
    JobExplorer jobExplorer;

    @Autowired
    JobRepository jobRepository;

    @Autowired
    ReconController reconController;

    @Autowired
    MockMvc mockMvc;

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
    void servesWorkbenchAndStaticAssets() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("index.html"));
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "Settlement reconciliation")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "REFERENCE BENCHMARK")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "metric-written")));
        mockMvc.perform(get("/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "startReconciliation")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "/reconciliations/latest")));
        mockMvc.perform(get("/styles.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        ".benchmark-grid")));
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
                .addLong("bankImportId", bankId)
                .addLong("internalImportId", internalId)
                .toJobParameters());
        int firstMatchCount = jdbc.queryForObject("select count(*) from match", Integer.class);

        jobLauncher.run(reconcileJob, new JobParametersBuilder()
                .addLong("run.id", 2L)
                .addLong("bankImportId", bankId)
                .addLong("internalImportId", internalId)
                .toJobParameters());
        int secondMatchCount = jdbc.queryForObject("select count(*) from match", Integer.class);

        assertThat(firstMatchCount).isEqualTo(1);
        assertThat(secondMatchCount).isEqualTo(firstMatchCount);
    }

    @Test
    void batchOnlyUsesInternalTransactionsFromThePairedImport() throws Exception {
        jdbc.update("insert into import_file(source,filename,sha256) values ('INTERNAL','paired.csv','" +
                "c".repeat(64) + "')");
        long internalId = jdbc.queryForObject(
                "select id from import_file where filename='paired.csv'", Long.class);
        jdbc.update("insert into import_file(source,filename,sha256) values ('INTERNAL','unpaired.csv','" +
                "d".repeat(64) + "')");
        long unpairedInternalId = jdbc.queryForObject(
                "select id from import_file where filename='unpaired.csv'", Long.class);
        jdbc.update("insert into import_file(source,filename,sha256) values ('BANK','bank.csv','" +
                "e".repeat(64) + "')");
        long bankId = jdbc.queryForObject(
                "select id from import_file where filename='bank.csv'", Long.class);
        jdbc.update("""
                insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,file_id)
                values (1,42,'ABC','ABC',10000,'USD','2026-01-01','PAYMENT',?),
                       (2,43,'UNPAIRED','UNPAIRED',5000,'USD','2026-01-01','PAYMENT',?)
                """, internalId, unpairedInternalId);
        jdbc.update("""
                insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date)
                values (1,?,1,'42','ABC','ABC',9910,'USD','2026-01-02')
                """, bankId);

        jobLauncher.run(reconcileJob, new JobParametersBuilder()
                .addLong("run.id", 3L)
                .addLong("bankImportId", bankId)
                .addLong("internalImportId", internalId)
                .toJobParameters());

        assertThat(jdbc.queryForObject(
                "select count(*) from match_item where internal_txn_id=1", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from exception_case where internal_txn_id=2", Integer.class)).isZero();
    }

    @Test
    void onlyTheLaterIdenticalStatementLineIsClassifiedAsDuplicate() throws Exception {
        jdbc.update("insert into import_file(source,filename,sha256) values ('INTERNAL','duplicate-internal.csv','" +
                "f".repeat(64) + "')");
        long internalId = jdbc.queryForObject(
                "select id from import_file where filename='duplicate-internal.csv'", Long.class);
        jdbc.update("insert into import_file(source,filename,sha256) values ('BANK','duplicate-bank.csv','" +
                "e".repeat(64) + "')");
        long bankId = jdbc.queryForObject(
                "select id from import_file where filename='duplicate-bank.csv'", Long.class);
        jdbc.update("""
                insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,file_id)
                values (1,42,'ABC','ABC',10000,'USD','2026-01-01','PAYMENT',?)
                """, internalId);
        jdbc.update("""
                insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date)
                values (10,?,1,'42','ABC','ABC',9910,'USD','2026-01-02'),
                       (11,?,2,'42','ABC','ABC',9910,'USD','2026-01-02')
                """, bankId, bankId);

        jobLauncher.run(reconcileJob, new JobParametersBuilder()
                .addLong("run.id", 4L)
                .addLong("bankImportId", bankId)
                .addLong("internalImportId", internalId)
                .toJobParameters());

        assertThat(jdbc.queryForObject(
                "select count(*) from match where statement_line_id=10", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select reason from exception_case where statement_line_id=11", String.class))
                .isEqualTo("DUPLICATE");
    }

    @Test
    void unexplainedFeeExceptionLinksTheInternalTransactionAndPreventsMissingBankDuplicate()
            throws Exception {
        long internalId = createImport("INTERNAL", "fee-internal.csv", 'k');
        long bankId = createImport("BANK", "fee-bank.csv", 'l');
        long gross = 10_000;
        long expectedNet = ExactRule.net(gross);
        jdbc.update("""
                insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,file_id)
                values (1,42,'FEE-1','FEE-1',?,'USD','2026-01-01','PAYMENT',?)
                """, gross, internalId);
        jdbc.update("""
                insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date)
                values (20,?,1,'42','FEE-1','FEE-1',?,'USD','2026-01-02')
                """, bankId, expectedNet - 25);

        JobExecution execution = jobLauncher.run(
                reconcileJob, jobParameters(bankId, internalId, 4501L));

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(jdbc.queryForList("""
                select reason
                from exception_case
                where statement_line_id=20 and internal_txn_id=1
                """, String.class)).containsExactly("UNEXPLAINED_FEE");
        assertThat(jdbc.queryForObject("""
                select count(*)
                from exception_case
                where internal_txn_id=1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from match_item where internal_txn_id=1", Integer.class)).isZero();
    }

    @Test
    void tenThousandTransactionsAcrossMerchantPartitionsMatchWithoutDuplicateClaims() throws Exception {
        int transactionCount = 10_000;
        StringBuilder internalCsv = new StringBuilder(
                "id,merchant_id,reference,amount,currency,booked_at,kind,settlement_id\n");
        StringBuilder bankCsv = new StringBuilder(
                "id,file_line,merchant_hint,reference_raw,amount,currency,value_date,settlement_id\n");
        for (int i = 1; i <= transactionCount; i++) {
            int merchantId = 1 + (i % 25);
            long amount = 10_000L + (i * 37L % 500_000L);
            String reference = "PAY-" + i;
            internalCsv.append(i).append(',').append(merchantId).append(',')
                    .append(reference).append(',').append(amount)
                    .append(",USD,2026-01-01,PAYMENT,\n");
            bankCsv.append(i).append(',').append(i).append(',')
                    .append(merchantId).append(',').append(reference).append(',')
                    .append(ExactRule.net(amount)).append(",USD,2026-01-02,\n");
        }

        long internalImportId = importService.importFile(new MockMultipartFile(
                "file", "internal-10k.csv", "text/csv",
                internalCsv.toString().getBytes(StandardCharsets.UTF_8)), "INTERNAL");
        long bankImportId = importService.importFile(new MockMultipartFile(
                "file", "bank-10k.csv", "text/csv",
                bankCsv.toString().getBytes(StandardCharsets.UTF_8)), "BANK");

        long started = System.nanoTime();
        JobExecution execution = jobLauncher.run(
                reconcileJob, jobParameters(bankImportId, internalImportId, 4500L));
        long elapsedNanos = System.nanoTime() - started;

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(execution.getStepExecutions()).hasSizeGreaterThan(1);
        int statementLines = jdbc.queryForObject(
                "select count(*) from statement_line where file_id=?", Integer.class, bankImportId);
        int matchedPairs = jdbc.queryForObject("""
                select count(*)
                from match m
                join statement_line s on s.id=m.statement_line_id
                join match_item mi on mi.match_id=m.id
                join internal_txn t on t.id=mi.internal_txn_id
                where s.file_id=? and t.file_id=? and s.id=t.id
                """, Integer.class, bankImportId, internalImportId);
        int totalMatchedPairs = jdbc.queryForObject("""
                select count(*)
                from match m
                join statement_line s on s.id=m.statement_line_id
                join match_item mi on mi.match_id=m.id
                join internal_txn t on t.id=mi.internal_txn_id
                where s.file_id=? and t.file_id=?
                """, Integer.class, bankImportId, internalImportId);
        int duplicateClaims = jdbc.queryForObject("""
                select count(*)
                from (
                    select mi.internal_txn_id
                    from match_item mi
                    join internal_txn t on t.id=mi.internal_txn_id
                    where t.file_id=?
                    group by mi.internal_txn_id
                    having count(*) > 1
                ) duplicate_claims
                """, Integer.class, internalImportId);
        long throughput = statementLines * 1_000_000_000L / elapsedNanos;

        assertThat(statementLines).isEqualTo(transactionCount);
        assertThat(matchedPairs).isEqualTo(transactionCount);
        assertThat(totalMatchedPairs).isEqualTo(transactionCount);
        assertThat(duplicateClaims).isZero();
        assertThat(throughput).isGreaterThanOrEqualTo(500);
        assertThat(jdbc.queryForObject("""
                select count(*)
                from exception_case e
                join statement_line s on s.id=e.statement_line_id
                where s.file_id=?
                """, Integer.class, bankImportId)).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*)
                from exception_case e
                join internal_txn t on t.id=e.internal_txn_id
                where t.file_id=?
                """, Integer.class, internalImportId)).isZero();
        var status = reconController.status(execution.getId());
        assertThat(((Number) status.get("statementLines")).intValue()).isEqualTo(transactionCount);
        assertThat(((Number) status.get("matches")).intValue()).isEqualTo(transactionCount);
        assertThat(((Number) status.get("exceptions")).intValue()).isZero();
        assertThat(((Number) status.get("written")).longValue()).isEqualTo(transactionCount);
        mockMvc.perform(get("/reconciliations/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(execution.getId()))
                .andExpect(jsonPath("$.written").value(transactionCount));
    }

    @Test
    void abruptProcessExitAndRestartMatchesAnUninterruptedRun(@TempDir Path tempDir) throws Exception {
        long baselineInternalId = createImport("INTERNAL", "baseline-internal.csv", 'g');
        long baselineBankId = createImport("BANK", "baseline-bank.csv", 'h');
        long restartedInternalId = createImport("INTERNAL", "restart-internal.csv", 'i');
        long restartedBankId = createImport("BANK", "restart-bank.csv", 'j');
        int transactionCount = 1205;
        insertMatchingTransactions(baselineInternalId, baselineBankId, 1, transactionCount);
        insertMatchingTransactions(restartedInternalId, restartedBankId, 10001, transactionCount);

        JobParameters baselineParameters = jobParameters(baselineBankId, baselineInternalId, 5001L);
        JobExecution baselineExecution = jobLauncher.run(reconcileJob, baselineParameters);
        assertThat(baselineExecution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        List<String> baselineMatches = matchFingerprint(baselineBankId, baselineInternalId);

        JobParameters restartParameters = jobParameters(restartedBankId, restartedInternalId, 5002L);
        Path childOutput = tempDir.resolve("crash-process.log");
        Process child = startCrashProcess(
                restartParameters, postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword(), childOutput);
        boolean exited = child.waitFor(90, TimeUnit.SECONDS);
        if (!exited) {
            child.destroyForcibly();
            child.waitFor(10, TimeUnit.SECONDS);
        }
        String childLog = Files.readString(childOutput);
        assertThat(exited)
                .withFailMessage("Crash test child did not exit in time:\n%s", childLog)
                .isTrue();
        assertThat(child.exitValue())
                .withFailMessage("Crash test child exited unexpectedly:\n%s", childLog)
                .isEqualTo(73);

        assertThat(matchCount(restartedBankId)).isEqualTo(1000);
        JobExecution crashedExecution = findExecution(restartParameters);
        assertThat(crashedExecution.getStatus()).isEqualTo(BatchStatus.STARTED);
        markCrashedExecutionFailed(crashedExecution);

        JobExecution restartedExecution = jobLauncher.run(reconcileJob, restartParameters);

        assertThat(restartedExecution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(matchFingerprint(restartedBankId, restartedInternalId))
                .containsExactlyElementsOf(baselineMatches);
        assertThat(matchCount(restartedBankId)).isEqualTo(transactionCount);
        assertThat(jdbc.queryForObject(
                "select count(*) from exception_case where statement_line_id in " +
                        "(select id from statement_line where file_id=?)", Integer.class, restartedBankId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "select count(*) from exception_case where internal_txn_id in " +
                        "(select id from internal_txn where file_id=?)", Integer.class, restartedInternalId))
                .isZero();
    }

    private long createImport(String source, String filename, char hashCharacter) {
        jdbc.update("insert into import_file(source,filename,sha256) values (?,?,?)",
                source, filename, String.valueOf(hashCharacter).repeat(64));
        return jdbc.queryForObject("select id from import_file where filename=?", Long.class, filename);
    }

    private void insertMatchingTransactions(long internalImportId, long bankImportId, long firstId, int count) {
        List<Object[]> internalRows = new ArrayList<>(count);
        List<Object[]> statementRows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long id = firstId + i;
            long amount = 10000L + i * 10L;
            String reference = "RESTART-" + i;
            internalRows.add(new Object[]{
                    id, 42, reference, reference, amount, "USD",
                    LocalDate.of(2026, 1, 1), "PAYMENT", null, internalImportId
            });
            statementRows.add(new Object[]{
                    id, bankImportId, i + 1, "42", reference, reference,
                    ExactRule.net(amount), "USD", LocalDate.of(2026, 1, 2), null
            });
        }
        jdbc.batchUpdate("""
                insert into internal_txn(id,merchant_id,reference,reference_norm,amount,currency,booked_at,kind,settlement_id,file_id)
                values (?,?,?,?,?,?,?,?,?,?)
                """, internalRows);
        jdbc.batchUpdate("""
                insert into statement_line(id,file_id,line_no,merchant_hint,reference_raw,reference_norm,amount,currency,value_date,settlement_id)
                values (?,?,?,?,?,?,?,?,?,?)
                """, statementRows);
    }

    private JobParameters jobParameters(long bankImportId, long internalImportId, long runId) {
        return new JobParametersBuilder()
                .addLong("bankImportId", bankImportId)
                .addLong("internalImportId", internalImportId)
                .addLong("run.id", runId)
                .toJobParameters();
    }

    private Process startCrashProcess(
            JobParameters parameters,
            String jdbcUrl,
            String username,
            String password,
            Path output) throws Exception {
        String classPath = System.getProperty(
                "surefire.test.class.path", System.getProperty("java.class.path"));
        String javaExecutable = Path.of(
                System.getProperty("java.home"),
                "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java"
        ).toString();
        return new ProcessBuilder(
                javaExecutable,
                "-cp",
                classPath,
                "com.h3d1.recon.batch.CrashAfterSecondChunkProcess",
                jdbcUrl,
                username,
                password,
                String.valueOf(parameters.getLong("bankImportId")),
                String.valueOf(parameters.getLong("internalImportId")),
                String.valueOf(parameters.getLong("run.id")))
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
    }

    private JobExecution findExecution(JobParameters parameters) {
        for (JobInstance instance : jobExplorer.getJobInstances(reconcileJob.getName(), 0, 100)) {
            JobExecution execution = jobExplorer.getLastJobExecution(instance);
            if (execution != null && parameters.equals(execution.getJobParameters())) {
                return execution;
            }
        }
        throw new AssertionError("Could not find crashed reconciliation job execution");
    }

    private void markCrashedExecutionFailed(JobExecution execution) {
        LocalDateTime endedAt = LocalDateTime.now();
        for (StepExecution stepExecution : execution.getStepExecutions()) {
            stepExecution.setStatus(BatchStatus.FAILED);
            stepExecution.setExitStatus(ExitStatus.FAILED);
            stepExecution.setEndTime(endedAt);
            jobRepository.update(stepExecution);
        }
        execution.setStatus(BatchStatus.FAILED);
        execution.setExitStatus(ExitStatus.FAILED);
        execution.setEndTime(endedAt);
        jobRepository.update(execution);
    }

    private List<String> matchFingerprint(long bankImportId, long internalImportId) {
        return jdbc.query("""
                select s.reference_norm || '|' || t.reference_norm || '|' || m.rule
                from match m
                join statement_line s on s.id=m.statement_line_id
                join match_item mi on mi.match_id=m.id
                join internal_txn t on t.id=mi.internal_txn_id
                where s.file_id=? and t.file_id=?
                order by s.reference_norm,t.reference_norm,m.rule
                """, (rs, rowNum) -> rs.getString(1), bankImportId, internalImportId);
    }

    private int matchCount(long bankImportId) {
        return jdbc.queryForObject("""
                select count(*)
                from match m join statement_line s on s.id=m.statement_line_id
                where s.file_id=?
                """, Integer.class, bankImportId);
    }

    @Test
    @EnabledIfSystemProperty(named = "runSyntheticBenchmark", matches = "true")
    void runSyntheticScenarios() throws Exception {
        String configuredScenarios = System.getProperty("benchmarkScenarios", "low,default,high");
        for (String scenario : configuredScenarios.split(",")) {
            scenario = scenario.trim();
            if (!java.util.List.of("low", "default", "high").contains(scenario)) {
                throw new IllegalArgumentException("Unsupported benchmark scenario: " + scenario);
            }
            cleanDatabase();
            Path scenarioDir = Path.of("..", "eval", "scenarios", scenario).normalize();
            byte[] internal = Files.readAllBytes(scenarioDir.resolve("internal.csv"));
            byte[] bank = Files.readAllBytes(scenarioDir.resolve("bank.csv"));

            MockMultipartFile internalFile = new MockMultipartFile(
                    "file", "internal.csv", "text/csv", internal);
            MockMultipartFile bankFile = new MockMultipartFile(
                    "file", "bank.csv", "text/csv", bank);
            long internalImportStarted = System.nanoTime();
            long internalId = importService.importFile(internalFile, "INTERNAL");
            long internalImportMillis = (System.nanoTime() - internalImportStarted) / 1_000_000;
            long bankImportStarted = System.nanoTime();
            long bankId = importService.importFile(bankFile, "BANK");
            long bankImportMillis = (System.nanoTime() - bankImportStarted) / 1_000_000;

            long started = System.nanoTime();
            jobLauncher.run(reconcileJob, new JobParametersBuilder()
                    .addLong("run.id", System.nanoTime())
                    .addLong("bankImportId", bankId)
                    .addLong("internalImportId", internalId)
                    .toJobParameters());
            long elapsedMillis = (System.nanoTime() - started) / 1_000_000;
            int lineCount = jdbc.queryForObject(
                    "select count(*) from statement_line where file_id=?", Integer.class, bankId);
            int internalCount = jdbc.queryForObject(
                    "select count(*) from internal_txn where file_id=?", Integer.class, internalId);

            Files.createDirectories(scenarioDir);
            try (BufferedWriter writer = Files.newBufferedWriter(scenarioDir.resolve("matches.csv"))) {
                writer.write("statement_line_id,internal_txn_id,rule,actual_break\n");
                jdbc.query("""
                        select mi.internal_txn_id, m.statement_line_id, m.rule
                        from match m
                        join match_item mi on mi.match_id=m.id
                        order by m.statement_line_id, mi.internal_txn_id
                        """, rs -> {
                    try {
                        writer.write(rs.getLong("statement_line_id") + "," +
                                rs.getLong("internal_txn_id") + "," +
                                rs.getString("rule") + ",\n");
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
                                "," + rs.getString("reason") + "\n");
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
                jdbc.query("""
                        select internal_txn_id,reason
                        from exception_case
                        where internal_txn_id is not null
                          and statement_line_id is null
                        order by internal_txn_id
                        """, rs -> {
                    try {
                        writer.write("," + rs.getLong("internal_txn_id") + ",," +
                                rs.getString("reason") + "\n");
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }

            Files.writeString(
                    scenarioDir.resolve("runtime.txt"),
                    "internal_rows=" + internalCount
                            + "\ninternal_import_elapsed_millis=" + internalImportMillis
                            + "\nbank_rows=" + lineCount
                            + "\nbank_import_elapsed_millis=" + bankImportMillis
                            + "\nstatement_lines=" + lineCount
                            + "\nelapsed_millis=" + elapsedMillis + "\n");
        }
    }
}
