package com.spandan.llm_gateway_guard;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@ConditionalOnProperty(name = {"gateway.kafka.enabled", "gateway.clickhouse.enabled"}, havingValue = "true")
public class KafkaConsumerErrors {
    @Bean
    DefaultErrorHandler usageErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(2000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
