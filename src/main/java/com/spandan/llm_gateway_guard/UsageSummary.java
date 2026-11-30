package com.spandan.llm_gateway_guard;

import java.math.BigDecimal;

// CORE: Immutable aggregated totals for a tenant
public record UsageSummary(
        long totalRequests,
        long blockedRequests,
        long inputTokens,
        long outputTokens,
        BigDecimal estimatedCost
) {
    // Convenience factory for unknown tenants
    public static UsageSummary empty() {
        return new UsageSummary(0, 0, 0, 0, new BigDecimal("0.0000"));
    }
}
