package com.spandan.llm_gateway_guard;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CostCalculatorTest {

    private CostCalculator calculator;

    @BeforeEach
    void setUp() {
        PricingProperties pricing = new PricingProperties(
                new BigDecimal("0.50"),
                new BigDecimal("1.50")
        );
        calculator = new CostCalculator(pricing);
    }

    @Test
    void zeroTokens_returnsZeroCost() {
        // 1. Zero tokens gives zero cost: 0.0000
        BigDecimal cost = calculator.cost(0, 0);
        assertEquals(new BigDecimal("0.0000"), cost);
    }

    @Test
    void thousandInputTokens_returnsExactInputPrice() {
        // 2. 1000 input tokens at $0.50/1k gives exactly $0.5000
        BigDecimal cost = calculator.cost(1000, 0);
        assertEquals(new BigDecimal("0.5000"), cost);
    }

    @Test
    void inputAndOutputTokens_bothAppliedAndAdded() {
        // 3. 1000 input ($0.50) + 1000 output ($1.50) = $2.0000
        BigDecimal cost = calculator.cost(1000, 1000);
        assertEquals(new BigDecimal("2.0000"), cost);
    }

    @Test
    void nonRoundTokens_roundsAsExpected() {
        // 4. 1 input ($0.0005) + 1 output ($0.0015) = $0.0020
        BigDecimal cost = calculator.cost(1, 1);
        assertEquals(new BigDecimal("0.0020"), cost);
    }
}
