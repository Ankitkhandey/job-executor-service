package com.jobexecutorservice.job_executor_service.controller;

import com.jobexecutorservice.job_executor_service.dto.JobQueryResponse;
import com.jobexecutorservice.job_executor_service.dto.JobRequest;
import com.jobexecutorservice.job_executor_service.dto.JobResponse;
import com.jobexecutorservice.job_executor_service.service.JobService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/jobs")
public class JobController {

    private static final Logger log = LoggerFactory.getLogger(JobController.class);
    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    @PostMapping
    public ResponseEntity<JobResponse> submitJob(
            @RequestBody JobRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        log.info("submitJob called");
        return ResponseEntity.accepted()
                .body(jobService.submitJob(request, idempotencyKey));
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobResponse> getJob(@PathVariable("id") String jobId) {
        log.info("getJob called");
        return ResponseEntity.ok(jobService.getJob(jobId));
    }

    @GetMapping
    public ResponseEntity<JobQueryResponse> listJobs(
            @RequestParam(value = "status", required = false) String status) {
        log.info("listJobs called");
        return ResponseEntity.ok(jobService.listJobs(status));
    }

    @GetMapping("/dlq")
    public ResponseEntity<JobQueryResponse> listDlq() {
        log.info("listDlq called");
        return ResponseEntity.ok(jobService.listDlq());
    }
}
