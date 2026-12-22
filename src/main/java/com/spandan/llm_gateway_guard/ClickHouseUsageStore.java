package com.spandan.llm_gateway_guard;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

// Store only telemetry metadata. No prompt or response bodies are persisted.
@Component
@ConditionalOnProperty(name = "gateway.clickhouse.enabled", havingValue = "true")
public class ClickHouseUsageStore {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final String url;
    private final String user;
    private final String password;
    private final JsonMapper mapper;
    private final CostCalculator calculator;

    public ClickHouseUsageStore(@Value("${gateway.clickhouse.url}") String url,
                               @Value("${gateway.clickhouse.user}") String user,
                               @Value("${gateway.clickhouse.password}") String password,
                               JsonMapper mapper, CostCalculator calculator) {
        this.url = url.replaceAll("/+$", "");
        this.user = user;
        this.password = password;
        this.mapper = mapper;
        this.calculator = calculator;
    }

    public void insert(String topic, int partition, long offset, UsageEvent event) {
        BigDecimal cost = event.estimatedCost() == null
                ? calculator.cost(event.inputTokens(), event.outputTokens()) : event.estimatedCost();
        // A broker replay may insert the same position again. Analytics deduplicate it.
        var row = Map.of("topic", topic, "partition_id", partition, "offset_id", offset,
                "tenant_id", event.tenantId(), "occurred_at_ms", event.timestamp().toEpochMilli(),
                "input_tokens", event.inputTokens(), "output_tokens", event.outputTokens(),
                "blocked", event.blocked() ? 1 : 0, "estimated_cost", cost);
        execute("INSERT INTO default.usage_events FORMAT JSONEachRow\n" + mapper.writeValueAsString(row), "");
    }

    public UsageSummary summaryFor(String tenant) {
        String query = """
            SELECT count(), sum(b), sum(i), sum(o), sum(c)
            FROM (
              SELECT any(blocked) AS b, any(input_tokens) AS i,
                     any(output_tokens) AS o, any(estimated_cost) AS c
              FROM default.usage_events
              WHERE tenant_id = {tenant:String}
              GROUP BY topic, partition_id, offset_id
            ) FORMAT TabSeparated
            """;
        // Server-side query parameter rather than string interpolation into SQL.
        String[] values = execute(query, "?param_tenant=" + URLEncoder.encode(tenant, StandardCharsets.UTF_8))
                .strip().split("\\t");
        if (values.length != 5) throw new IllegalStateException("Unexpected ClickHouse response");
        return new UsageSummary(Long.parseLong(values[0]), Long.parseLong(values[1]),
                Long.parseLong(values[2]), Long.parseLong(values[3]), new BigDecimal(values[4]));
    }

    private String execute(String query, String parameters) {
        var request = HttpRequest.newBuilder(URI.create(url + "/" + parameters))
                .header("X-ClickHouse-User", user).header("X-ClickHouse-Key", password)
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString(query)).build();
        try {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("ClickHouse HTTP " + response.statusCode());
            return response.body();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("ClickHouse interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("ClickHouse unavailable", ex);
        }
    }
}
