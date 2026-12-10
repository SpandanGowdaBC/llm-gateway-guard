package com.spandan.llm_gateway_guard;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

// CORE: Active only when gateway.kafka.enabled=false (or not set)
@Component
@ConditionalOnProperty(name = "gateway.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpUsageEventPublisher implements UsageEventPublisher {

    @Override
    public void publish(UsageEvent event) {
        // Intentionally does nothing when Kafka publishing is disabled
    }
}
