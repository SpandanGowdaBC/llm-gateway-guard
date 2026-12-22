package com.spandan.llm_gateway_guard;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = {"gateway.kafka.enabled", "gateway.clickhouse.enabled"}, havingValue = "true")
public class KafkaUsageEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(KafkaUsageEventConsumer.class);
    private final ClickHouseUsageStore store;
    private final JsonMapper mapper;

    public KafkaUsageEventConsumer(ClickHouseUsageStore store, JsonMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    @KafkaListener(topics = "${gateway.kafka.topic:usage-events}")
    public void consume(ConsumerRecord<String, String> record) {
        UsageEvent event;
        try {
            event = mapper.readValue(record.value(), UsageEvent.class);
            if (event == null || event.tenantId() == null || event.tenantId().isBlank()
                    || !event.tenantId().equals(record.key()) || event.timestamp() == null
                    || event.inputTokens() < 0 || event.outputTokens() < 0
                    || (event.estimatedCost() != null && event.estimatedCost().signum() < 0)) {
                throw new IllegalArgumentException("Invalid usage event");
            }
        } catch (RuntimeException ex) {
            // Malformed or mismatched messages are skipped, not logged with sensitive payloads.
            log.warn("Invalid usage event at partition {}, offset {}", record.partition(), record.offset());
            return;
        }
        // A DB error propagates to Kafka's listener error handler instead of acknowledging success.
        store.insert(record.topic(), record.partition(), record.offset(), event);
    }
}
