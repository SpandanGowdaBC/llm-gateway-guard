package com.spandan.llm_gateway_guard;

import java.time.Instant;

// CORE: Immutable receipt capturing a single request's usage
public record UsageEvent(
    String tenantId,
    Instant timestamp,
    int inputTokens,
    int outputTokens,
    boolean blocked
) {}
