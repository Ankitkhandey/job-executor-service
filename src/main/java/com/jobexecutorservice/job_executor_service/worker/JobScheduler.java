package com.jobexecutorservice.job_executor_service.worker;

import com.jobexecutorservice.job_executor_service.domain.Job;
import com.jobexecutorservice.job_executor_service.domain.JobStatus;
import com.jobexecutorservice.job_executor_service.repository.JobRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class JobScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobScheduler.class);
    private final JobRepository jobRepository;
    private final JobWorker jobWorker;
    private final ThreadPoolTaskExecutor jobExecutor;
    private final int batchSize;
    private final long tenantConcurrencyLimit;
    private final Counter jobsLeased;

    public JobScheduler(JobRepository jobRepository,
                        JobWorker jobWorker,
                        ThreadPoolTaskExecutor jobExecutor,
                        @Value("${app.scheduler.batch-size:5}") int batchSize,
                        @Value("${app.tenant.concurrency-limit:5}") long tenantConcurrencyLimit,
                        MeterRegistry meterRegistry) {
        this.jobRepository = jobRepository;
        this.jobWorker = jobWorker;
        this.jobExecutor = jobExecutor;
        this.batchSize = batchSize;
        this.tenantConcurrencyLimit = tenantConcurrencyLimit;
        this.jobsLeased = meterRegistry.counter("jobs_leased_total");
    }

    @Scheduled(fixedDelayString = "${app.scheduler.fixed-delay-ms:2000}")
    public void pollAndProcess() {
        Instant now = Instant.now();
        jobRepository.updateStatusForEligibleJobs(
                JobStatus.FAILED,
                JobStatus.PENDING,
                now,
                now);
        List<Job> jobs = jobRepository.findByStatusAndNextRunAtLessThanEqualOrderByCreatedAtAsc(
                JobStatus.PENDING,
                now,
                PageRequest.of(0, batchSize));
        if (jobs.isEmpty()) {
            return;
        }
        log.info("scheduler found {} job(s)", jobs.size());
        for (Job job : jobs) {
            long runningCount = jobRepository.countByTenantIdAndStatus(job.getTenantId(), JobStatus.RUNNING);
            if (runningCount >= tenantConcurrencyLimit) {
                continue;
            }
            int leased = jobRepository.updateStatusIfMatch(
                    job.getId(),
                    JobStatus.PENDING,
                    JobStatus.RUNNING,
                    now,
                    now);
            if (leased == 1) {
                jobsLeased.increment();
                MDC.put("jobId", job.getId());
                try {
                    log.info("job_leased jobId={} tenantId={}", job.getId(), job.getTenantId());
                } finally {
                    MDC.remove("jobId");
                }
                jobExecutor.execute(() -> jobWorker.process(job.getId()));
            }
        }
    }
}
