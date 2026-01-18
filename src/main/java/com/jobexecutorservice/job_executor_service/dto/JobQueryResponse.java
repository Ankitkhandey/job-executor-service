package com.jobexecutorservice.job_executor_service.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class JobQueryResponse {
    private List<JobResponse> jobs;
}
