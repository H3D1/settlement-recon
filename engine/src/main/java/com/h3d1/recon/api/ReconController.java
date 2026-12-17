package com.h3d1.recon.api;

import com.h3d1.recon.service.ImportService;
import com.h3d1.recon.service.ReconciliationService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;

import java.util.List;
import java.util.Map;

@RestController
public class ReconController {
    private final ImportService imports;
    private final ReconciliationService reconciliation;
    private final JdbcTemplate jdbc;
    private final JobLauncher jobLauncher;
    private final Job reconcileJob;

    public ReconController(ImportService imports, ReconciliationService reconciliation, JdbcTemplate jdbc,
                            JobLauncher jobLauncher, Job reconcileJob) {
        this.imports = imports;
        this.reconciliation = reconciliation;
        this.jdbc = jdbc;
        this.jobLauncher = jobLauncher;
        this.reconcileJob = reconcileJob;
    }

    @PostMapping("/imports")
    public Map<String,Object> upload(@RequestParam MultipartFile file, @RequestParam String source) throws Exception {
        long id = imports.importFile(file, source);
        return Map.of("importId", id, "filename", file.getOriginalFilename());
    }

    @PostMapping("/reconciliations")
    public Map<String,Object> start(@RequestParam long importId) {
        try {
            var execution = jobLauncher.run(reconcileJob, new JobParametersBuilder()
                    .addLong("importId", importId)
                    .addLong("run.id", System.nanoTime())
                    .toJobParameters());
            return Map.of("jobId", execution.getId(), "status", execution.getStatus().name());
        } catch (Exception e) {
            throw new RuntimeException("Unable to start reconciliation job", e);
        }
    }

    @GetMapping("/reconciliations/{id}")
    public Map<String,Object> status(@PathVariable long id) {
        return reconciliation.status(id);
    }

    @GetMapping("/exceptions")
    public List<Map<String,Object>> exceptions(
            @RequestParam(required=false) String reason,
            @RequestParam(required=false) String status,
            @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="100") int size) {
        String sql = "select * from exception_case where 1=1";
        java.util.List<Object> args = new java.util.ArrayList<>();
        if (reason != null) { sql += " and reason=?"; args.add(reason); }
        if (status != null) { sql += " and status=?"; args.add(status); }
        sql += " order by id limit ? offset ?";
        args.add(size);
        args.add(page * size);
        return jdbc.queryForList(sql, args.toArray());
    }

    @PostMapping("/exceptions/{id}/resolve")
    public Map<String,String> resolve(@PathVariable long id, @RequestBody Map<String,Object> body) {
        String action = String.valueOf(body.getOrDefault("action", "WRITE_OFF"));
        String status = "MATCH_MANUALLY".equals(action) ? "RESOLVED" : "WRITE_OFF".equals(action) ? "WRITTEN_OFF" : "OPEN";
        jdbc.update("update exception_case set status=? where id=?", status, id);
        jdbc.update("insert into audit_event(entity,entity_id,action,actor,detail) values ('exception_case',?,?,'API',?::jsonb)",
                id, action, com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode()
                        .put("note", String.valueOf(body.getOrDefault("note",""))).toString());
        return Map.of("id", String.valueOf(id), "status", status);
    }

    @GetMapping("/matches/{id}")
    public Map<String,Object> match(@PathVariable long id) {
        return jdbc.queryForMap("""
                select m.*, coalesce(array_agg(mi.internal_txn_id order by mi.internal_txn_id)::text,'{}') as txn_ids
                from match m left join match_item mi on mi.match_id=m.id
                where m.id=? group by m.id
                """, id);
    }
}
