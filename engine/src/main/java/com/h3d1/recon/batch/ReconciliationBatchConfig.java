package com.h3d1.recon.batch;

import com.h3d1.recon.domain.InternalTxn;
import com.h3d1.recon.domain.StatementLine;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.partition.support.Partitioner;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.database.JdbcPagingItemReader;
import org.springframework.batch.item.database.builder.JdbcPagingItemReaderBuilder;
import org.springframework.batch.item.database.support.PostgresPagingQueryProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.core.step.builder.TaskletStepBuilder;

import javax.sql.DataSource;
import java.util.Map;

@Configuration
public class ReconciliationBatchConfig {
    @Bean
    @org.springframework.batch.core.configuration.annotation.StepScope
    public Partitioner merchantPartitioner(
            JdbcTemplate jdbc,
            @Value("#{jobParameters['internalImportId']}") Long internalImportId) {
        return new MerchantPartitioner(jdbc, internalImportId);
    }

    @Bean
    @org.springframework.batch.core.configuration.annotation.StepScope
    public JdbcPagingItemReader<StatementLine> statementReader(
            DataSource dataSource,
            @Value("#{stepExecutionContext['merchantId']}") Integer merchantId,
            @Value("#{jobParameters['bankImportId']}") Long bankImportId) {
        PostgresPagingQueryProvider provider = new PostgresPagingQueryProvider();
        provider.setSelectClause("""
                s.id, s.file_id, s.line_no, s.merchant_hint, s.reference_raw,
                s.reference_norm, s.amount, s.currency, s.value_date, s.settlement_id
                """);
        provider.setFromClause("statement_line s");
        provider.setWhereClause("""
                where s.merchant_hint ~ '^[0-9]+$'
                  and s.merchant_hint::integer = :merchantId
                  and s.file_id = :bankImportId
                  and not exists (select 1 from match m where m.statement_line_id = s.id)
                  and not exists (select 1 from exception_case e where e.statement_line_id = s.id)
                """);
        provider.setSortKeys(Map.of("id", org.springframework.batch.item.database.Order.ASCENDING));

        return new JdbcPagingItemReaderBuilder<StatementLine>()
                .name("statementReader")
                .dataSource(dataSource)
                .queryProvider(provider)
                .parameterValues(Map.of(
                        "merchantId", merchantId == null ? -1 : merchantId,
                        "bankImportId", bankImportId == null ? -1L : bankImportId))
                .pageSize(1000)
                .rowMapper((rs, rowNum) -> new StatementLine(
                        rs.getLong("id"),
                        rs.getLong("file_id"),
                        rs.getInt("line_no"),
                        rs.getString("merchant_hint") == null
                                ? -1
                                : Integer.parseInt(rs.getString("merchant_hint").replaceAll("\\D", "")),
                        rs.getString("reference_raw"),
                        rs.getString("reference_norm"),
                        rs.getLong("amount"),
                        rs.getString("currency"),
                        rs.getDate("value_date").toLocalDate(),
                        rs.getString("settlement_id")))
                .build();
    }

    @Bean
    @org.springframework.batch.core.configuration.annotation.StepScope
    public ReconciliationItemProcessor reconciliationProcessor(
            JdbcTemplate jdbc,
            @Value("#{stepExecutionContext['merchantId']}") Integer merchantId,
            @Value("#{jobParameters['internalImportId']}") Long internalImportId,
            @Value("#{jobParameters['bankImportId']}") Long bankImportId) {
        int merchant = merchantId == null ? -1 : merchantId;
        if (internalImportId == null || bankImportId == null) {
            throw new IllegalArgumentException("bankImportId and internalImportId job parameters are required");
        }
        java.util.List<InternalTxn> unmatched = jdbc.query("""
                select t.id,t.merchant_id,t.reference,t.reference_norm,t.amount,t.currency,
                       t.booked_at,t.kind,t.settlement_id
                from internal_txn t
                join import_file i on i.id=t.file_id
                where t.merchant_id=?
                  and t.file_id=?
                  and i.source='INTERNAL'
                  and not exists (
                    select 1 from match_item mi where mi.internal_txn_id=t.id
                  )
                """, (rs, rowNum) -> new InternalTxn(
                        rs.getLong("id"),
                        rs.getInt("merchant_id"),
                        rs.getString("reference"),
                        rs.getString("reference_norm"),
                        rs.getLong("amount"),
                        rs.getString("currency"),
                        rs.getDate("booked_at").toLocalDate(),
                        rs.getString("kind"),
                        rs.getString("settlement_id")),
                merchant, internalImportId);
        java.util.Set<Long> duplicateLineIds = new java.util.HashSet<>(jdbc.queryForList("""
                select id
                from (
                    select id, row_number() over (
                        partition by merchant_hint, reference_raw, amount, currency, value_date, settlement_id
                        order by id
                    ) as occurrence
                    from statement_line
                    where file_id=? and merchant_hint=?
                ) duplicate_lines
                where occurrence > 1
                """, Long.class, bankImportId, Integer.toString(merchant)));
        return new ReconciliationItemProcessor(unmatched, duplicateLineIds);
    }

    @Bean
    public ReconciliationItemWriter reconciliationWriter(JdbcTemplate jdbc) {
        return new ReconciliationItemWriter(jdbc);
    }

    @Bean
    public Step reconcilePartitionStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            JdbcPagingItemReader<StatementLine> statementReader,
            ReconciliationItemProcessor reconciliationProcessor,
            ReconciliationItemWriter reconciliationWriter) {
        return new StepBuilder("reconcilePartitionStep", jobRepository)
                .<StatementLine, ReconciliationItemProcessor.Result>chunk(1000, transactionManager)
                .reader(statementReader)
                .processor(reconciliationProcessor)
                .writer(reconciliationWriter)
                .build();
    }

    @Bean
    public Step reconcileMasterStep(
            JobRepository jobRepository,
            Partitioner merchantPartitioner,
            @Qualifier("reconcilePartitionStep")
            Step reconcilePartitionStep) {
        SimpleAsyncTaskExecutor executor =
                new SimpleAsyncTaskExecutor("reconcile-");
        executor.setConcurrencyLimit(8);
        return new StepBuilder("reconcileMasterStep", jobRepository)
                .partitioner(reconcilePartitionStep.getName(), merchantPartitioner)
                .step(reconcilePartitionStep)
                .gridSize(250)
                .taskExecutor(executor)
                .build();
    }

    @Bean
    public Job reconcileJob(
            JobRepository jobRepository,
            @Qualifier("reconcileMasterStep") Step reconcileMasterStep,
            @Qualifier("missingBankStep") Step missingBankStep) {
        return new JobBuilder("reconcileJob", jobRepository)
                .start(reconcileMasterStep)
                .next(missingBankStep)
                .build();
    }

    @Bean
    public MissingBankTasklet missingBankTasklet(JdbcTemplate jdbc) {
        return new MissingBankTasklet(jdbc);
    }

    @Bean
    public Step missingBankStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            MissingBankTasklet missingBankTasklet) {
        return new StepBuilder("missingBankStep", jobRepository)
                .tasklet(missingBankTasklet, transactionManager)
                .build();
    }
}
