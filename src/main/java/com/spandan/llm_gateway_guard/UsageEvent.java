package com.spandan.llm_gateway_guard;

import java.time.Instant;
import java.math.BigDecimal;

// CORE: Immutable receipt capturing a single request's usage
public record UsageEvent(
    String tenantId,
    Instant timestamp,
    int inputTokens,
    int outputTokens,
    boolean blocked,
    BigDecimal estimatedCost
) {
    // Older Kafka messages and existing callers do not require a cost field.
    public UsageEvent(String tenantId, Instant timestamp, int inputTokens, int outputTokens, boolean blocked) {
        this(tenantId, timestamp, inputTokens, outputTokens, blocked, null);
    }

    public UsageEvent withEstimatedCost(BigDecimal cost) {
        return new UsageEvent(tenantId, timestamp, inputTokens, outputTokens, blocked, cost);
    }
}
