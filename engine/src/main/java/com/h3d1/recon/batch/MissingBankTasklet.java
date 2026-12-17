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
        Long importId = (Long) context.getStepContext()
                .getJobParameters()
                .get("importId");
        if (importId == null) return RepeatStatus.FINISHED;

        int count = jdbc.queryForObject("""
                select count(*)
                from internal_txn t
                join import_file i on i.id=t.file_id
                where i.id=(select min(id) from import_file where source='INTERNAL')
                  and not exists (
                    select 1 from match_item mi where mi.internal_txn_id=t.id
                  )
                  and not exists (
                    select 1 from exception_case e
                    where e.internal_txn_id=t.id
                  )
                """, Integer.class);
        jdbc.update("""
                insert into exception_case(internal_txn_id,reason)
                select t.id,'MISSING_IN_BANK'
                from internal_txn t
                join import_file i on i.id=t.file_id
                where i.source='INTERNAL'
                  and not exists (
                    select 1 from match_item mi where mi.internal_txn_id=t.id
                  )
                  and not exists (
                    select 1 from exception_case e
                    where e.internal_txn_id=t.id
                  )
                """);
        contribution.incrementWriteCount(count);
        return RepeatStatus.FINISHED;
    }
}
