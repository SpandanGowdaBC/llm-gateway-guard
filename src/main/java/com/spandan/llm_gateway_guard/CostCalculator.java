package com.spandan.llm_gateway_guard;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component // CORE: Spring bean for cost calculations
public class CostCalculator {

    private static final BigDecimal ONE_THOUSAND = new BigDecimal("1000");
    private static final int SCALE = 4;

    private final PricingProperties pricing;

    public CostCalculator(PricingProperties pricing) {
        this.pricing = pricing;
    }

    public BigDecimal cost(long inputTokens, long outputTokens) {
        // CORE: Exact financial calculation with scaling and half-up rounding
        BigDecimal inputCost = BigDecimal.valueOf(inputTokens)
                .multiply(pricing.inputPer1k())
                .divide(ONE_THOUSAND, SCALE, RoundingMode.HALF_UP);

        BigDecimal outputCost = BigDecimal.valueOf(outputTokens)
                .multiply(pricing.outputPer1k())
                .divide(ONE_THOUSAND, SCALE, RoundingMode.HALF_UP);

        return inputCost.add(outputCost);
    }
}
