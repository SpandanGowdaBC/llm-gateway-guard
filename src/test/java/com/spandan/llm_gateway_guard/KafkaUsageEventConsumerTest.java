package com.spandan.llm_gateway_guard;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class KafkaUsageEventConsumerTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final ClickHouseUsageStore store = mock(ClickHouseUsageStore.class);
    private final KafkaUsageEventConsumer consumer = new KafkaUsageEventConsumer(store, mapper);

    @Test
    void storesValidEventAndBrokerPosition() {
        var event = new UsageEvent("acme", Instant.EPOCH, 1, 2, false);
        consumer.consume(new ConsumerRecord<>("usage-events", 0, 42L, "acme", mapper.writeValueAsString(event)));
        verify(store).insert("usage-events", 0, 42L, event);
    }

    @Test
    void skipsInvalidPayloadAndMismatchedTenant() {
        consumer.consume(new ConsumerRecord<>("usage-events", 0, 1L, "acme", "not json"));
        var event = new UsageEvent("other", Instant.EPOCH, 1, 2, false);
        consumer.consume(new ConsumerRecord<>("usage-events", 0, 2L, "acme", mapper.writeValueAsString(event)));
        verifyNoInteractions(store);
    }

    @Test
    void persistenceFailurePropagatesForRetry() {
        var event = new UsageEvent("acme", Instant.EPOCH, 1, 2, false);
        doThrow(new IllegalStateException("unavailable")).when(store).insert("usage-events", 0, 42L, event);
        assertThrows(IllegalStateException.class, () ->
                consumer.consume(new ConsumerRecord<>("usage-events", 0, 42L, "acme", mapper.writeValueAsString(event))));
    }
}
