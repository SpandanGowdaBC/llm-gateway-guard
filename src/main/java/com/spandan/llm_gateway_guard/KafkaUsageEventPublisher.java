package com.spandan.llm_gateway_guard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// CORE: Active only when gateway.kafka.enabled=true
@Component
@ConditionalOnProperty(name = "gateway.kafka.enabled", havingValue = "true")
public class KafkaUsageEventPublisher implements UsageEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaUsageEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final String topic;
    private final CostCalculator costCalculator;

    @Autowired
    public KafkaUsageEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                    JsonMapper jsonMapper,
                                    @Value("${gateway.kafka.topic:usage-events}") String topic, CostCalculator costCalculator) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
        this.topic = topic;
        this.costCalculator = costCalculator;
    }

    public KafkaUsageEventPublisher(KafkaTemplate<String, String> kafkaTemplate, JsonMapper jsonMapper, String topic) {
        this(kafkaTemplate, jsonMapper, topic, new CostCalculator(new PricingProperties(null, null)));
    }

    @Override
    public void publish(UsageEvent event) {
        try {
            // CORE: Serialize event to JSON and send with tenantId as the Kafka key
            String payload = jsonMapper.writeValueAsString(event.withEstimatedCost(costCalculator.cost(event.inputTokens(), event.outputTokens())));
            var future = kafkaTemplate.send(topic, event.tenantId(), payload);
            if (future != null) {
                future.whenComplete((res, ex) -> {
                    if (ex != null) { // CORE: Warn with tenantId & error only; never throw
                        log.warn("Failed to publish usage event for tenant {}: {}",
                                event.tenantId(), ex.getMessage());
                    }
                });
            }
        } catch (Exception ex) {
            log.warn("Failed to publish usage event for tenant {}: {}",
                    event.tenantId(), ex.getMessage());
        }
    }
}
