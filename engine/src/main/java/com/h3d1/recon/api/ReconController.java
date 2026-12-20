package com.h3d1.recon.api;

import com.h3d1.recon.service.ImportService;
import com.h3d1.recon.service.ReconciliationService;
import com.h3d1.recon.service.ExceptionService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.explore.JobExplorer;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
public class ReconController {
    private final ImportService imports;
    private final ReconciliationService reconciliation;
    private final JdbcTemplate jdbc;
    private final JobLauncher jobLauncher;
    private final Job reconcileJob;
    private final JobExplorer jobExplorer;
    private final ExceptionService exceptionService;

    public ReconController(ImportService imports, ReconciliationService reconciliation, JdbcTemplate jdbc,
                            JobLauncher jobLauncher, Job reconcileJob, JobExplorer jobExplorer,
                            ExceptionService exceptionService) {
        this.imports = imports;
        this.reconciliation = reconciliation;
        this.jdbc = jdbc;
        this.jobLauncher = jobLauncher;
        this.reconcileJob = reconcileJob;
        this.jobExplorer = jobExplorer;
        this.exceptionService = exceptionService;
    }

    @PostMapping("/imports")
    public Map<String,Object> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("source") String source) throws Exception {
        long id = imports.importFile(file, source);
        return Map.of("importId", id, "filename", file.getOriginalFilename());
    }

    @PostMapping("/reconciliations")
    public Map<String,Object> start(
            @RequestParam("bankImportId") long bankImportId,
            @RequestParam("internalImportId") long internalImportId) {
        validateImportSource(bankImportId, "BANK", "bankImportId");
        validateImportSource(internalImportId, "INTERNAL", "internalImportId");
        try {
            var execution = jobLauncher.run(reconcileJob, new JobParametersBuilder()
                    .addLong("bankImportId", bankImportId)
                    .addLong("internalImportId", internalImportId)
                    .addLong("run.id", System.nanoTime())
                    .toJobParameters());
            return Map.of("jobId", execution.getId(), "status", execution.getStatus().name());
        } catch (Exception e) {
            throw new RuntimeException("Unable to start reconciliation job", e);
        }
    }

    private void validateImportSource(long importId, String expectedSource, String parameterName) {
        Integer count = jdbc.queryForObject(
                "select count(*) from import_file where id=? and source=?",
                Integer.class,
                importId,
                expectedSource);
        if (count == null || count != 1) {
            throw new ResponseStatusException(
                    BAD_REQUEST, parameterName + " must reference an " + expectedSource + " import");
        }
    }

    @GetMapping("/reconciliations/{id}")
    public Map<String,Object> status(@PathVariable("id") long id) {
        var execution = jobExplorer.getJobExecution(id);
        if (execution == null) {
            throw new ResponseStatusException(NOT_FOUND, "reconciliation job not found: " + id);
        }
        Long bankImportId = execution.getJobParameters().getLong("bankImportId");
        Long internalImportId = execution.getJobParameters().getLong("internalImportId");
        if (bankImportId == null || internalImportId == null) {
            throw new ResponseStatusException(
                    BAD_REQUEST, "reconciliation job is missing its paired import parameters");
        }
        long writeCount = execution.getStepExecutions().stream()
                .filter(step -> step.getStepName().startsWith("reconcilePartitionStep:")
                        || step.getStepName().equals("missingBankStep"))
                .mapToLong(step -> step.getWriteCount())
                .sum();
        int statementLines = jdbc.queryForObject(
                "select count(*) from statement_line where file_id=?",
                Integer.class,
                bankImportId);
        int matches = jdbc.queryForObject("""
                select count(*)
                from match m
                join statement_line s on s.id=m.statement_line_id
                where s.file_id=?
                """, Integer.class, bankImportId);
        int exceptions = jdbc.queryForObject("""
                select count(*)
                from exception_case e
                where e.status='OPEN'
                  and (
                    exists (
                      select 1 from statement_line s
                      where s.id=e.statement_line_id and s.file_id=?
                    )
                    or exists (
                      select 1 from internal_txn t
                      where t.id=e.internal_txn_id and t.file_id=?
                    )
                  )
                """, Integer.class, bankImportId, internalImportId);

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("jobId", execution.getId());
        status.put("status", execution.getStatus().name());
        status.put("startedAt", execution.getStartTime());
        status.put("finishedAt", execution.getEndTime());
        status.put("statementLines", statementLines);
        status.put("matches", matches);
        status.put("exceptions", exceptions);
        status.put("written", writeCount);
        return status;
    }

    @GetMapping("/reconciliations/latest")
    public ResponseEntity<Map<String,Object>> latest() {
        var instances = jobExplorer.findJobInstancesByJobName(reconcileJob.getName(), 0, 1);
        if (instances.isEmpty()) {
            return ResponseEntity.noContent().build();
        }
        JobExecution execution = jobExplorer.getLastJobExecution(instances.get(0));
        if (execution == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(status(execution.getId()));
    }

    @GetMapping("/exceptions")
    public List<Map<String,Object>> exceptions(
            @RequestParam(name="reason", required=false) String reason,
            @RequestParam(name="status", required=false) String status,
            @RequestParam(name="olderThanDays", required=false) Integer olderThanDays,
            @RequestParam(name="page", defaultValue="0") int page,
            @RequestParam(name="size", defaultValue="100") int size) {
        if (page < 0) throw new ResponseStatusException(BAD_REQUEST, "page must be >= 0");
        if (size < 1 || size > 500) throw new ResponseStatusException(BAD_REQUEST,
                "size must be between 1 and 500");
        if (olderThanDays != null && olderThanDays < 0) {
            throw new ResponseStatusException(BAD_REQUEST, "olderThanDays must be >= 0");
        }
        String sql = "select * from exception_case where 1=1";
        java.util.List<Object> args = new java.util.ArrayList<>();
        if (reason != null) { sql += " and reason=?"; args.add(reason); }
        if (status != null) { sql += " and status=?"; args.add(status); }
        if (olderThanDays != null) {
            sql += " and opened_at < now() - (? * interval '1 day')";
            args.add(olderThanDays);
        }
        sql += " order by id limit ? offset ?";
        args.add(size);
        args.add(page * size);
        return jdbc.queryForList(sql, args.toArray());
    }

    @PostMapping("/exceptions/{id}/resolve")
    public Map<String,String> resolve(
            @PathVariable("id") long id,
            @RequestBody ExceptionService.ResolutionRequest request) {
        return exceptionService.resolve(id, request);
    }

    @GetMapping("/matches/{id}")
    public Map<String,Object> match(@PathVariable("id") long id) {
        return jdbc.queryForMap("""
                select m.*, coalesce(jsonb_agg(mi.internal_txn_id order by mi.internal_txn_id),'[]'::jsonb) as txn_ids
                from match m left join match_item mi on mi.match_id=m.id
                where m.id=? group by m.id
                """, id);
    }
}
