package com.spandan.llm_gateway_guard;

// CORE: Contract for recording and querying usage metrics
public interface UsageTracker {
    void record(UsageEvent event);
    UsageSummary summaryFor(String tenantId);
}
