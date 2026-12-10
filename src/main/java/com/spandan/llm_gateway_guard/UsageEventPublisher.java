package com.spandan.llm_gateway_guard;

// CORE: Contract for publishing usage events without tying callers to Kafka
public interface UsageEventPublisher {
    void publish(UsageEvent event);
}
