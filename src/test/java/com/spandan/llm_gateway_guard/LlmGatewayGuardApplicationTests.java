package com.spandan.llm_gateway_guard;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "gateway.kafka.enabled=false")
class LlmGatewayGuardApplicationTests {

	@Test
	void contextLoads() {
	}

}
