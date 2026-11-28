package com.spandan.llm_gateway_guard;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryUsageTrackerTest {

    private InMemoryUsageTracker tracker;

    @BeforeEach
    void setUp() {
        tracker = new InMemoryUsageTracker();
    }

    @Test
    void singleEvent_updatesAllCountersCorrectly() {
        // 1. Single Event: 1 request, 10 input tokens, 20 output tokens, not blocked
        tracker.record(new UsageEvent("acme", Instant.now(), 10, 20, false));

        UsageSummary summary = tracker.summaryFor("acme");
        assertEquals(1, summary.totalRequests());
        assertEquals(0, summary.blockedRequests());
        assertEquals(10, summary.inputTokens());
        assertEquals(20, summary.outputTokens());
    }

    @Test
    void blockedEvent_incrementsTotalAndBlockedRequests() {
        // 2. Blocked Event: 1 blocked request
        tracker.record(new UsageEvent("acme", Instant.now(), 5, 0, true));

        UsageSummary summary = tracker.summaryFor("acme");
        assertEquals(1, summary.totalRequests());
        assertEquals(1, summary.blockedRequests());
    }

    @Test
    void multipleTenants_stayCompletelyIsolated() {
        // 3. Tenant Separation: acme has 1, globex has 2
        tracker.record(new UsageEvent("acme", Instant.now(), 10, 10, false));
        tracker.record(new UsageEvent("globex", Instant.now(), 5, 5, false));
        tracker.record(new UsageEvent("globex", Instant.now(), 5, 5, false));

        UsageSummary acmeSummary = tracker.summaryFor("acme");
        UsageSummary globexSummary = tracker.summaryFor("globex");

        assertEquals(1, acmeSummary.totalRequests());
        assertEquals(2, globexSummary.totalRequests());
    }

    @Test
    void unknownTenant_safelyReturnsZeroes() {
        // 4. Unknown Tenant: asking for unseen tenant returns zeroes
        UsageSummary summary = tracker.summaryFor("ghost-company");

        assertEquals(0, summary.totalRequests());
        assertEquals(0, summary.blockedRequests());
        assertEquals(0, summary.inputTokens());
        assertEquals(0, summary.outputTokens());
    }

    @Test
    void concurrentUpdates_preserveExactTotalsWithoutLostUpdates() throws InterruptedException {
        // 5. Concurrency: 10 threads x 100 requests = 1,000 total
        int threadCount = 10;
        int requestsPerThread = 100;
        int totalExpected = threadCount * requestsPerThread;

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(totalExpected);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                for (int j = 0; j < requestsPerThread; j++) {
                    // CORE: Multiple threads recording concurrently to the same tenant
                    tracker.record(new UsageEvent("acme", Instant.now(), 2, 3, false));
                    latch.countDown();
                }
            });
        }

        boolean finishedInTime = latch.await(5, TimeUnit.SECONDS);
        executor.shutdown();

        assertTrue(finishedInTime, "All threads should finish within 5 seconds");
        UsageSummary summary = tracker.summaryFor("acme");
        assertEquals(1000, summary.totalRequests());
        assertEquals(2000, summary.inputTokens());
        assertEquals(3000, summary.outputTokens());
    }
}
