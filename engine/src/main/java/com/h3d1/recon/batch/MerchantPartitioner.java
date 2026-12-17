package com.h3d1.recon.batch;

import org.springframework.batch.core.partition.support.Partitioner;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;

public class MerchantPartitioner implements Partitioner {
    private final JdbcTemplate jdbc;

    public MerchantPartitioner(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, ExecutionContext> partition(int gridSize) {
        Map<String, ExecutionContext> partitions = new HashMap<>();
        jdbc.queryForList("select distinct merchant_id from internal_txn order by merchant_id",
                        Integer.class)
                .forEach(merchantId -> {
                    ExecutionContext context = new ExecutionContext();
                    context.putInt("merchantId", merchantId);
                    partitions.put("merchant-" + merchantId, context);
                });
        if (partitions.isEmpty()) {
            partitions.put("empty", new ExecutionContext());
        }
        return partitions;
    }
}
