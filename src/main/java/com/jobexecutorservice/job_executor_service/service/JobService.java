package com.jobexecutorservice.job_executor_service.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobexecutorservice.job_executor_service.domain.Job;
import com.jobexecutorservice.job_executor_service.domain.JobStatus;
import com.jobexecutorservice.job_executor_service.dto.JobQueryResponse;
import com.jobexecutorservice.job_executor_service.dto.JobRequest;
import com.jobexecutorservice.job_executor_service.dto.JobResponse;
import com.jobexecutorservice.job_executor_service.exception.ErrorMessages;
import com.jobexecutorservice.job_executor_service.exception.JobNotFoundException;
import com.jobexecutorservice.job_executor_service.exception.RateLimitExceededException;
import com.jobexecutorservice.job_executor_service.Security.TenantContext;
import com.jobexecutorservice.job_executor_service.ratelimit.RateLimiterService;
import com.jobexecutorservice.job_executor_service.repository.JobRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);

    private final JobRepository jobRepository;
    private final ObjectMapper objectMapper;
    private final RateLimiterService rateLimiterService;
    private final TenantContext tenantContext;
    private final Counter jobsCreated;
    private final Counter jobsRateLimited;

    public JobService(JobRepository jobRepository,
                      ObjectMapper objectMapper,
                      RateLimiterService rateLimiterService,
                      MeterRegistry meterRegistry,
                      TenantContext tenantContext) {
        this.jobRepository = jobRepository;
        this.objectMapper = objectMapper;
        this.rateLimiterService = rateLimiterService;
        this.jobsCreated = meterRegistry.counter("jobs_created_total");
        this.jobsRateLimited = meterRegistry.counter("rate_limited_total");
        this.tenantContext = tenantContext;
    }

    @Transactional
    public JobResponse submitJob(JobRequest request, String idempotencyKey) {
        String tenantId = tenantContext.tenantId();
        if (!rateLimiterService.allowRequest(tenantId)) {
            jobsRateLimited.increment();
            throw new RateLimitExceededException(ErrorMessages.RATE_LIMIT_EXCEEDED);
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            return jobRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)
                    .map(job -> new JobResponse(job.getId(), job.getStatus().name()))
                    .orElseGet(() -> createJob(request, tenantId, idempotencyKey));
        }
        return createJob(request, tenantId, null);
    }

    @Transactional(readOnly = true)
    public JobResponse getJob(String jobId) {
        String tenantId = tenantContext.tenantId();
        return jobRepository.findByIdAndTenantId(jobId, tenantId)
                .map(job -> new JobResponse(job.getId(), job.getStatus().name()))
                .orElseThrow(() -> new JobNotFoundException(ErrorMessages.JOB_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public JobQueryResponse listJobs(String status) {
        String tenantId = tenantContext.tenantId();
        List<Job> jobs;
        if (status == null || status.isBlank()) {
            jobs = jobRepository.findByTenantId(tenantId);
        } else {
            JobStatus jobStatus;
            try {
                jobStatus = JobStatus.valueOf(status);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(ErrorMessages.INVALID_STATUS);
            }
            jobs = jobRepository.findByTenantIdAndStatus(tenantId, jobStatus);
        }
        return new JobQueryResponse(toResponses(jobs));
    }

    @Transactional(readOnly = true)
    public JobQueryResponse listDlq() {
        String tenantId = tenantContext.tenantId();
        List<Job> jobs = jobRepository.findByTenantIdAndStatus(tenantId, JobStatus.DEAD_LETTER);
        return new JobQueryResponse(toResponses(jobs));
    }

    private JobResponse createJob(JobRequest request, String tenantId, String idempotencyKey) {
        Job job = new Job();
        job.setId(UUID.randomUUID().toString());
        job.setTenantId(tenantId);
        job.setType(request.getType());
        job.setPayload(serializePayload(request));
        job.setStatus(JobStatus.PENDING);
        job.setIdempotencyKey(idempotencyKey);
        job.setRetryCount(0);
        job.setMaxRetries(3);
        job.setNextRunAt(Instant.now().plusMillis(3000));
        job.setLeasedAt(null);
        Job saved = jobRepository.save(job);
        jobsCreated.increment();
        MDC.put("jobId", saved.getId());
        try {
            log.info("job_submitted jobId={} tenantId={}", saved.getId(), tenantId);
        } finally {
            MDC.remove("jobId");
        }
        return new JobResponse(saved.getId(), saved.getStatus().name());
    }

    private String serializePayload(JobRequest request) {
        try {
            return objectMapper.writeValueAsString(request.getPayload());
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(ErrorMessages.INVALID_PAYLOAD);
        }
    }

    private List<JobResponse> toResponses(List<Job> jobs) {
        return jobs.stream()
                .map(job -> new JobResponse(job.getId(), job.getStatus().name()))
                .collect(Collectors.toList());
    }
}
