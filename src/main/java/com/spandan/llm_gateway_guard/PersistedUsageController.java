package com.spandan.llm_gateway_guard;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@ConditionalOnProperty(name = "gateway.clickhouse.enabled", havingValue = "true")
public class PersistedUsageController {
    private final ClickHouseUsageStore store;

    public PersistedUsageController(ClickHouseUsageStore store) {
        this.store = store;
    }

    @GetMapping("/api/usage/persisted")
    public UsageSummary persistedUsage() {
        try {
            return store.summaryFor(TenantContext.getTenantId());
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Persisted usage unavailable");
        }
    }
}
