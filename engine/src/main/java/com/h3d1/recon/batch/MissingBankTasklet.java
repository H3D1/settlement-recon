package com.h3d1.recon.batch;

import org.springframework.batch.core.StepContribution;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.jdbc.core.JdbcTemplate;

public class MissingBankTasklet implements Tasklet {
    private final JdbcTemplate jdbc;

    public MissingBankTasklet(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public RepeatStatus execute(StepContribution contribution, ChunkContext context) {
        Long internalImportId = (Long) context.getStepContext()
                .getJobParameters()
                .get("internalImportId");
        if (internalImportId == null) {
            throw new IllegalArgumentException("internalImportId job parameter is required");
        }

        int count = jdbc.queryForObject("""
                select count(*)
                from internal_txn t
                join import_file i on i.id=t.file_id
                where i.id=? and i.source='INTERNAL'
                  and not exists (
                    select 1 from match_item mi where mi.internal_txn_id=t.id
                  )
                  and not exists (
                    select 1 from exception_case e
                    where e.internal_txn_id=t.id
                  )
                """, Integer.class, internalImportId);
        jdbc.update("""
                insert into exception_case(internal_txn_id,reason)
                select t.id,'MISSING_IN_BANK'
                from internal_txn t
                join import_file i on i.id=t.file_id
                where i.id=? and i.source='INTERNAL'
                  and not exists (
                    select 1 from match_item mi where mi.internal_txn_id=t.id
                  )
                  and not exists (
                    select 1 from exception_case e
                    where e.internal_txn_id=t.id
                  )
                """, internalImportId);
        contribution.incrementWriteCount(count);
        return RepeatStatus.FINISHED;
    }
}
