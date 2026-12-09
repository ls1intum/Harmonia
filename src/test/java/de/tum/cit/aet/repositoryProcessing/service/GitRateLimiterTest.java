package de.tum.cit.aet.repositoryProcessing.service;

import de.tum.cit.aet.core.config.ArtemisConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class GitRateLimiterTest {

    @Test
    void acquire_spacesConcurrentCallersByInterval() throws Exception {
        // 600 per minute = one slot every 100 ms
        GitRateLimiter limiter = new GitRateLimiter(600);
        List<Long> grantedAt = Collections.synchronizedList(new ArrayList<>());

        ExecutorService executor = Executors.newFixedThreadPool(4);
        for (int i = 0; i < 4; i++) {
            executor.submit(() -> {
                limiter.acquire();
                grantedAt.add(System.nanoTime());
                return null;
            });
        }
        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        List<Long> sorted = new ArrayList<>(grantedAt);
        Collections.sort(sorted);
        assertThat(sorted).hasSize(4);
        for (int i = 1; i < sorted.size(); i++) {
            assertThat(TimeUnit.NANOSECONDS.toMillis(sorted.get(i) - sorted.get(i - 1))).isGreaterThanOrEqualTo(90);
        }
    }

    @Test
    void constructor_fallsBackToDefaultWhenUnconfigured() throws Exception {
        GitRateLimiter limiter = new GitRateLimiter(new ArtemisConfig());

        long start = System.nanoTime();
        limiter.acquire();
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(100);
    }
}
