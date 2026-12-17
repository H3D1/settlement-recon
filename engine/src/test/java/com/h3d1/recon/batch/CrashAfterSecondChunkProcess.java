package com.h3d1.recon.batch;

import com.h3d1.recon.EngineApplication;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

public final class CrashAfterSecondChunkProcess {
    private CrashAfterSecondChunkProcess() {
    }

    public static void main(String[] args) throws Exception {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder()
                .sources(EngineApplication.class, CrashAfterSecondChunkConfiguration.class)
                .properties(
                        "spring.batch.job.enabled=false",
                        "spring.main.web-application-type=none",
                        "spring.main.banner-mode=off")
                .run(
                        "--spring.datasource.url=" + args[0],
                        "--spring.datasource.username=" + args[1],
                        "--spring.datasource.password=" + args[2])) {
            JobLauncher launcher = context.getBean(JobLauncher.class);
            Job job = context.getBean("reconcileJob", Job.class);
            launcher.run(job, new JobParametersBuilder()
                    .addLong("bankImportId", Long.parseLong(args[3]))
                    .addLong("internalImportId", Long.parseLong(args[4]))
                    .addLong("run.id", Long.parseLong(args[5]))
                    .toJobParameters());
        }
    }
}
