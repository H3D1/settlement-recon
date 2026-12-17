package com.h3d1.recon.batch;

import org.springframework.batch.item.Chunk;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.concurrent.atomic.AtomicInteger;

@TestConfiguration(proxyBeanMethods = false)
class CrashAfterSecondChunkConfiguration {
    @Bean
    @Primary
    ReconciliationItemWriter crashAfterSecondChunkWriter(JdbcTemplate jdbc) {
        return new ReconciliationItemWriter(jdbc) {
            private final AtomicInteger writes = new AtomicInteger();

            @Override
            public void write(Chunk<? extends ReconciliationItemProcessor.Result> chunk) {
                super.write(chunk);
                if (writes.incrementAndGet() == 2) {
                    Runtime.getRuntime().halt(chunk.size() == 205 ? 73 : 74);
                }
            }
        };
    }
}
