package de.tum.cit.aet.repositoryProcessing.service;

import de.tum.cit.aet.core.config.ArtemisConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Spaces out Git operations (clone, pull) against Artemis evenly so that they stay below
 * Artemis' per-client limit for Git authentications (30 per minute by default). Requests beyond
 * that limit are rejected by Artemis with {@code 429 Too Many Requests}.
 * The rate is configured via {@code artemis.git-requests-per-minute}.
 */
@Slf4j
@Component
public class GitRateLimiter {

    static final int DEFAULT_REQUESTS_PER_MINUTE = 25;

    private final long intervalNanos;
    private long nextSlotNanos = System.nanoTime();

    @Autowired
    public GitRateLimiter(ArtemisConfig artemisConfig) {
        this(artemisConfig.getGitRequestsPerMinute() != null && artemisConfig.getGitRequestsPerMinute() > 0
                ? artemisConfig.getGitRequestsPerMinute()
                : DEFAULT_REQUESTS_PER_MINUTE);
    }

    GitRateLimiter(int requestsPerMinute) {
        this.intervalNanos = TimeUnit.MINUTES.toNanos(1) / requestsPerMinute;
        log.info("Limiting Git operations against Artemis to {} per minute", requestsPerMinute);
    }

    /**
     * Blocks until the caller may perform the next Git operation.
     *
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public void acquire() throws InterruptedException {
        long slot;
        synchronized (this) {
            slot = Math.max(System.nanoTime(), nextSlotNanos);
            nextSlotNanos = slot + intervalNanos;
        }
        long waitNanos = slot - System.nanoTime();
        if (waitNanos > 0) {
            TimeUnit.NANOSECONDS.sleep(waitNanos);
        }
    }
}
