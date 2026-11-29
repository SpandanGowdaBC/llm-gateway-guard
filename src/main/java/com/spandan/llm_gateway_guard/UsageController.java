package com.spandan.llm_gateway_guard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController // CORE: REST API controller
@RequestMapping("/api/usage")
public class UsageController {

    private final UsageTracker usageTracker;

    public UsageController(UsageTracker usageTracker) {
        this.usageTracker = usageTracker;
    }

    @GetMapping
    public UsageSummary getUsage() {
        // CORE: Read tenant directly from verified JWT context - never from caller parameters
        String tenantId = TenantContext.getTenantId();
        return usageTracker.summaryFor(tenantId);
    }
}
