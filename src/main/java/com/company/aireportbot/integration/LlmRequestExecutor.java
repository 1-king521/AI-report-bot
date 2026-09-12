package com.company.aireportbot.integration;

import com.company.aireportbot.config.LlmProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.Callable;

@Component
class LlmRequestExecutor {

    private static final Logger log = LoggerFactory.getLogger(LlmRequestExecutor.class);
    private final LlmProperties properties;

    LlmRequestExecutor(LlmProperties properties) {
        this.properties = properties;
    }

    LlmHttpResponse execute(String protocol, Callable<LlmHttpResponse> request) {
        int maxAttempts = properties.getMaxRetries() + 1;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            long startedAt = System.nanoTime();
            try {
                LlmHttpResponse response = request.call();
                long durationMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
                log.info("LLM request completed: protocol={}, model={}, attempt={}, status={}, durationMs={}",
                        protocol, properties.getModel(), attempt, response.status(), durationMs);
                if (attempt < maxAttempts && isRetryableStatus(response.status())) {
                    waitBeforeRetry(protocol, attempt);
                    continue;
                }
                return response;
            } catch (Exception ex) {
                long durationMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
                if (attempt >= maxAttempts) {
                    log.warn("LLM request failed after {} attempt(s): protocol={}, durationMs={}, error={}",
                            attempt, protocol, durationMs, ex.getMessage());
                    return new LlmHttpResponse(599, null, new byte[0]);
                }
                log.warn("LLM request attempt failed: protocol={}, attempt={}, durationMs={}, error={}",
                        protocol, attempt, durationMs, ex.getMessage());
                waitBeforeRetry(protocol, attempt);
            }
        }
        throw new IllegalStateException("LLM request retry loop terminated unexpectedly");
    }

    private boolean isRetryableStatus(int status) {
        return status == 429 || status >= 500 && status <= 599;
    }

    private void waitBeforeRetry(String protocol, int attempt) {
        long multiplier = 1L << Math.min(attempt - 1, 10);
        long delayMs = Math.min(properties.getRetryDelay().toMillis() * multiplier, 30_000L);
        log.info("Retrying LLM request: protocol={}, nextAttempt={}, backoffMs={}",
                protocol, attempt + 1, delayMs);
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to retry LLM request", ex);
        }
    }
}
