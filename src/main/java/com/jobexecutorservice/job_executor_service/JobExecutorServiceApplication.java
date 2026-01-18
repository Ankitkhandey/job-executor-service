package com.jobexecutorservice.job_executor_service;

import com.jobexecutorservice.job_executor_service.worker.JobRecovery;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class JobExecutorServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(JobExecutorServiceApplication.class, args);
	}

	@Bean
	CommandLineRunner recoverJobs(JobRecovery jobRecovery) {
		return args -> jobRecovery.recoverRunningJobs();
	}
}
