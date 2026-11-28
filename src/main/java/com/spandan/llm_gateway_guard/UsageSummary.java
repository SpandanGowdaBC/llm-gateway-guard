package com.spandan.llm_gateway_guard;

// CORE: Immutable aggregated totals for a tenant
public record UsageSummary(
    long totalRequests,
    long blockedRequests,
    long inputTokens,
    long outputTokens
) {
    // Convenience factory for unknown tenants
    public static UsageSummary empty() {
        return new UsageSummary(0, 0, 0, 0);
    }
}
