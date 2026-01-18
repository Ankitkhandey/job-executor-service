package com.jobexecutorservice.job_executor_service.ratelimit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class RateLimiterService {

    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final int capacityPerMinute;

    public RateLimiterService(@Value("${app.tenant.rate-limit-per-minute:10}") int capacityPerMinute) {
        this.capacityPerMinute = capacityPerMinute;
    }

    public boolean allowRequest(String tenantId) {
        TokenBucket bucket = buckets.computeIfAbsent(tenantId, id -> new TokenBucket(capacityPerMinute));
        return bucket.tryConsume();
    }

    private static class TokenBucket {
        private final int capacity;
        private final double refillTokensPerMs;
        private double tokens;
        private long lastRefillMs;

        private TokenBucket(int capacityPerMinute) {
            this.capacity = Math.max(1, capacityPerMinute);
            this.refillTokensPerMs = capacity / 60000.0;
            this.tokens = capacity;
            this.lastRefillMs = System.currentTimeMillis();
        }

        private synchronized boolean tryConsume() {
            refill();
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return true;
            }
            return false;
        }

        private void refill() {
            long now = System.currentTimeMillis();
            long elapsed = now - lastRefillMs;
            if (elapsed <= 0) {
                return;
            }
            double refill = elapsed * refillTokensPerMs;
            if (refill > 0) {
                tokens = Math.min(capacity, tokens + refill);
                lastRefillMs = now;
            }
        }
    }
}
