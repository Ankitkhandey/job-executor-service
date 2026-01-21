package com.jobexecutorservice.job_executor_service.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class ExecutorConfig {

    @Bean
    public ThreadPoolTaskExecutor jobExecutor(
            @Value("${app.executor.core-pool-size:4}") int corePoolSize,
            @Value("${app.executor.max-pool-size:8}") int maxPoolSize,
            @Value("${app.executor.queue-capacity:100}") int queueCapacity,
            @Value("${app.executor.thread-name-prefix:job-worker-}") String threadNamePrefix) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.initialize();
        return executor;
    }
}
