package com.spandan.llm_gateway_guard;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ClickHouseUsageStoreTest {
    private HttpServer server;
    private ClickHouseUsageStore store;
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> query = new AtomicReference<>();

    @BeforeEach
    void setup() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] result = (body.get().startsWith("INSERT") ? "" : "2\t1\t12\t24\t0.0420\n").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, result.length);
            try (var out = exchange.getResponseBody()) { out.write(result); }
        });
        server.start();
        store = new ClickHouseUsageStore("http://127.0.0.1:" + server.getAddress().getPort(), "demo", "demo",
                JsonMapper.builder().build(), new CostCalculator(new PricingProperties(null, null)));
    }

    @AfterEach
    void close() { server.stop(0); }

    @Test
    void writesOnlyMetadataWithKafkaPositionAndRecordedCost() {
        store.insert("usage-events", 1, 42, new UsageEvent("acme", Instant.EPOCH, 12, 24, false, new BigDecimal("0.1000")));
        assertTrue(body.get().startsWith("INSERT"));
        var row = JsonMapper.builder().build().readTree(body.get().split("\n", 2)[1]);
        assertEquals(42, row.get("offset_id").asInt());
        assertEquals("acme", row.get("tenant_id").asString());
        assertEquals(0, row.get("blocked").asInt());
        assertEquals(0, new BigDecimal("0.1000").compareTo(new BigDecimal(row.get("estimated_cost").toString())));
        assertFalse(body.get().contains("prompt"));
        assertFalse(body.get().contains("reply"));
    }

    @Test
    void summaryUsesTenantParameterAndDeduplicatesPositions() {
        var summary = store.summaryFor("tenant' OR 1=1");
        assertEquals(2, summary.totalRequests());
        assertEquals(1, summary.blockedRequests());
        assertEquals(new BigDecimal("0.0420"), summary.estimatedCost());
        assertTrue(body.get().contains("{tenant:String}"));
        assertFalse(body.get().contains("OR 1=1"));
        assertTrue(body.get().contains("GROUP BY topic, partition_id, offset_id"));
        assertTrue(query.get().startsWith("param_tenant="));
    }
}
