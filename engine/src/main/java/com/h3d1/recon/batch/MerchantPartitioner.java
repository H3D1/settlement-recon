package com.h3d1.recon.batch;

import org.springframework.batch.core.partition.support.Partitioner;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;

public class MerchantPartitioner implements Partitioner {
    private final JdbcTemplate jdbc;
    private final Long internalImportId;

    public MerchantPartitioner(JdbcTemplate jdbc, Long internalImportId) {
        this.jdbc = jdbc;
        this.internalImportId = internalImportId;
    }

    @Override
    public Map<String, ExecutionContext> partition(int gridSize) {
        if (internalImportId == null) {
            throw new IllegalArgumentException("internalImportId job parameter is required");
        }
        Map<String, ExecutionContext> partitions = new HashMap<>();
        jdbc.queryForList("""
                        select distinct merchant_id from internal_txn
                        where file_id=? order by merchant_id
                        """, Integer.class, internalImportId)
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
