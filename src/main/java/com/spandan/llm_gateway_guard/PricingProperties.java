package com.spandan.llm_gateway_guard;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

// CORE: Binds gateway.pricing.* properties into an immutable record
@ConfigurationProperties(prefix = "gateway.pricing")
public record PricingProperties(
        BigDecimal inputPer1k,
        BigDecimal outputPer1k
) {
    public PricingProperties {
        if (inputPer1k == null) inputPer1k = new BigDecimal("0.50");
        if (outputPer1k == null) outputPer1k = new BigDecimal("1.50");
    }
}
