package com.jobexecutorservice.job_executor_service.repository;

import com.jobexecutorservice.job_executor_service.domain.Job;
import com.jobexecutorservice.job_executor_service.domain.JobStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface JobRepository extends JpaRepository<Job, String> {

    Optional<Job> findByIdAndTenantId(String id, String tenantId);

    Optional<Job> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);

    List<Job> findByTenantId(String tenantId);

    List<Job> findByTenantIdAndStatus(String tenantId, JobStatus status);

    long countByTenantIdAndStatus(String tenantId, JobStatus status);

    List<Job> findByStatusAndNextRunAtLessThanEqualOrderByCreatedAtAsc(
            JobStatus status,
            Instant now,
            Pageable pageable);

    @Modifying
    @Transactional
    @Query("""
            update Job j
               set j.status = :newStatus,
                   j.leasedAt = :leasedAt,
                   j.updatedAt = :updatedAt
             where j.id = :id
               and j.status = :currentStatus
            """)
    int updateStatusIfMatch(
            @Param("id") String id,
            @Param("currentStatus") JobStatus currentStatus,
            @Param("newStatus") JobStatus newStatus,
            @Param("leasedAt") Instant leasedAt,
            @Param("updatedAt") Instant updatedAt);

    @Modifying
    @Transactional
    @Query("""
            update Job j
               set j.status = :newStatus,
                   j.leasedAt = null,
                   j.updatedAt = :updatedAt
             where j.status = :currentStatus
            """)
    int updateStatusForAll(
            @Param("currentStatus") JobStatus currentStatus,
            @Param("newStatus") JobStatus newStatus,
            @Param("updatedAt") Instant updatedAt);

    @Modifying
    @Transactional
    @Query("""
            update Job j
               set j.status = :newStatus,
                   j.leasedAt = null,
                   j.updatedAt = :updatedAt
             where j.status = :currentStatus
               and j.nextRunAt <= :now
            """)
    int updateStatusForEligibleJobs(
            @Param("currentStatus") JobStatus currentStatus,
            @Param("newStatus") JobStatus newStatus,
            @Param("now") Instant now,
            @Param("updatedAt") Instant updatedAt);
}
