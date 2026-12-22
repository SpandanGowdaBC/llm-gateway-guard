package com.spandan.llm_gateway_guard;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// CORE: Single shared bean tracking usage across all controllers and services
@Component
public class InMemoryUsageTracker implements UsageTracker {

    static class TenantCounters {
        final AtomicLong totalRequests = new AtomicLong(0);
        final AtomicLong blockedRequests = new AtomicLong(0);
        final AtomicLong inputTokens = new AtomicLong(0);
        final AtomicLong outputTokens = new AtomicLong(0);
    }

    // CORE: Thread-safe map storing usage per tenant
    private final ConcurrentHashMap<String, TenantCounters> map = new ConcurrentHashMap<>();
    private final CostCalculator costCalculator;

    @org.springframework.beans.factory.annotation.Autowired
    public InMemoryUsageTracker(CostCalculator costCalculator) {
        this.costCalculator = costCalculator;
    }

    // Convenience constructor for tests with default pricing
    public InMemoryUsageTracker() {
        this(new CostCalculator(new PricingProperties(null, null)));
    }

    @Override
    public void record(UsageEvent event) {
        // CORE: Atomically get or create counters, then increment thread-safe values
        TenantCounters counters = map.computeIfAbsent(event.tenantId(), k -> new TenantCounters());
        counters.totalRequests.incrementAndGet();
        if (event.blocked()) {
            counters.blockedRequests.incrementAndGet();
        }
        counters.inputTokens.addAndGet(event.inputTokens());
        counters.outputTokens.addAndGet(event.outputTokens());
    }

    @Override
    public UsageSummary summaryFor(String tenantId) {
        // CORE: Return zeroed summary if unknown, else snapshot of current values
        TenantCounters counters = map.get(tenantId);
        if (counters == null) {
            return UsageSummary.empty();
        }
        long inTokens = counters.inputTokens.get();
        long outTokens = counters.outputTokens.get();
        // CORE: Calculate estimated cost at READ time based on current pricing
        BigDecimal estimatedCost = costCalculator.cost(inTokens, outTokens);

        return new UsageSummary(
                counters.totalRequests.get(),
                counters.blockedRequests.get(),
                inTokens,
                outTokens,
                estimatedCost
        );
    }
}
