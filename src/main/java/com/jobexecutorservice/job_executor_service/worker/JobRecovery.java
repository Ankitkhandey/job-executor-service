package com.jobexecutorservice.job_executor_service.worker;

import com.jobexecutorservice.job_executor_service.domain.JobStatus;
import com.jobexecutorservice.job_executor_service.repository.JobRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JobRecovery {

    private static final Logger log = LoggerFactory.getLogger(JobRecovery.class);
    private final JobRepository jobRepository;

    public JobRecovery(JobRepository jobRepository) {
        this.jobRepository = jobRepository;
    }

    @Transactional
    public void recoverRunningJobs() {
        int updated = jobRepository.updateStatusForAll(
                JobStatus.RUNNING,
                JobStatus.PENDING,
                Instant.now());
        if (updated > 0) {
            log.info("recovered {} running job(s) to pending", updated);
        }
    }
}
