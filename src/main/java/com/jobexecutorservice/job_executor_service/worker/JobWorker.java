package com.jobexecutorservice.job_executor_service.worker;

import com.jobexecutorservice.job_executor_service.domain.Job;
import com.jobexecutorservice.job_executor_service.domain.JobStatus;
import com.jobexecutorservice.job_executor_service.repository.JobRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobWorker {

    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);
    private final JobRepository jobRepository;
    private final long runningDelayMs;
    private final long failedDelayMs;
    private final long retryBaseDelayMs;
    private final Counter jobsStarted;
    private final Counter jobsCompleted;
    private final Counter jobsFailed;
    private final Counter jobsRetried;
    private final Counter jobsDlq;

    public JobWorker(JobRepository jobRepository,
                     @Value("${app.worker.running-delay-ms:3000}") long runningDelayMs,
                     @Value("${app.worker.failed-delay-ms:3000}") long failedDelayMs,
                     @Value("${app.worker.retry-base-delay-ms:2000}") long retryBaseDelayMs,
                     MeterRegistry meterRegistry) {
        this.jobRepository = jobRepository;
        this.runningDelayMs = runningDelayMs;
        this.failedDelayMs = failedDelayMs;
        this.retryBaseDelayMs = retryBaseDelayMs;
        
        this.jobsStarted = meterRegistry.counter("jobs_started_total");
        this.jobsCompleted = meterRegistry.counter("jobs_completed_total");
        this.jobsFailed = meterRegistry.counter("jobs_failed_total");
        this.jobsRetried = meterRegistry.counter("jobs_retried_total");
        this.jobsDlq = meterRegistry.counter("jobs_dlq_total");
    }

    @Transactional
    public void process(String jobId) {
        Optional<Job> optionalJob = jobRepository.findById(jobId);
        if (optionalJob.isEmpty()) {
            log.warn("jobWorker skipping missing jobId={}", jobId);
            return;
        }
        Job job = optionalJob.get();
        if (job.getStatus() != JobStatus.RUNNING) {
            log.info("jobWorker skipping jobId={} status={}", jobId, job.getStatus());
            return;
        }
        MDC.put("jobId", jobId);
        jobsStarted.increment();
        try {
            log.info("job_started jobId={} tenantId={}", jobId, job.getTenantId());
        } finally {
            MDC.remove("jobId");
        }
        try {
            //this was mimicing work
            Thread.sleep(runningDelayMs);
            job.setStatus(JobStatus.DONE);
            job.setLeasedAt(null);
            jobRepository.save(job);
            jobsCompleted.increment();
            MDC.put("jobId", jobId);
            try {
                log.info("job_completed jobId={} tenantId={}", jobId, job.getTenantId());
            } finally {
                MDC.remove("jobId");
            }
        } catch (Exception ex) {
            jobsFailed.increment();
            MDC.put("jobId", jobId);
            try {
                log.info("job_failed jobId={} tenantId={}", jobId, job.getTenantId());
            } finally {
                MDC.remove("jobId");
            }
            int nextRetry = job.getRetryCount() + 1;
            if (nextRetry >= job.getMaxRetries()) {
                job.setStatus(JobStatus.DEAD_LETTER);
                jobsDlq.increment();
            } else {
                job.setRetryCount(nextRetry);
                job.setStatus(JobStatus.FAILED);
                job.setNextRunAt(Instant.now().plusMillis(failedDelayMs));
                jobsRetried.increment();
            }
            job.setLeasedAt(null);
            jobRepository.save(job);
        }
    }

    private long backoffDelayMs(int retryCount) {
        return retryBaseDelayMs * (1L << Math.max(0, retryCount - 1));
    }
}
