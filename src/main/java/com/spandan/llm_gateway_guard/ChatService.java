package com.spandan.llm_gateway_guard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service // CORE: business logic layer
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final LlmClient llmClient;
    private final PiiRedactor piiRedactor;
    private final InjectionScorer injectionScorer;
    private final UsageTracker usageTracker;
    private final UsageEventPublisher usageEventPublisher;

    public ChatService(LlmClient llmClient, PiiRedactor piiRedactor,
                       InjectionScorer injectionScorer, UsageTracker usageTracker,
                       UsageEventPublisher usageEventPublisher) {
        this.llmClient = llmClient;
        this.piiRedactor = piiRedactor;
        this.injectionScorer = injectionScorer;
        this.usageTracker = usageTracker;
        this.usageEventPublisher = usageEventPublisher;
    }

    public ChatResponse chat(String message) {
        String tenantId = TenantContext.getTenantId();

        // CORE 1: scan for injection before touching or redacting the text
        InjectionResult injectionResult = injectionScorer.score(message);
        if (injectionResult.decision() == Decision.BLOCK) {
            // CORE 2: record & publish security block before throwing exception
            recordAndPublish(new UsageEvent(tenantId, Instant.now(), 0, 0, true));
            throw new PromptInjectionException("Prompt injection detected: request blocked");
        }

        // CORE 3: sanitize sensitive PII only on allowed or flagged prompts
        RedactionResult redaction = piiRedactor.redact(message);

        // CORE 4: LLM client only receives safe, sanitized text
        String reply = llmClient.generateReply(redaction.redactedText());

        // CORE 5: track & publish token usage on completed requests
        int inputTokens = TokenEstimator.estimate(redaction.redactedText());
        int outputTokens = TokenEstimator.estimate(reply);
        recordAndPublish(new UsageEvent(tenantId, Instant.now(), inputTokens, outputTokens, false));

        return new ChatResponse(
                reply,
                tenantId,
                redaction.counts(),
                injectionResult.score(),
                injectionResult.decision(),
                injectionResult.matchedRules()
        );
    }

    private void recordAndPublish(UsageEvent event) {
        usageTracker.record(event);
        try {
            // CORE: publish event to Kafka; never let publisher errors break chat
            usageEventPublisher.publish(event);
        } catch (Exception ex) {
            log.warn("Usage event publisher failed for tenant {}: {}",
                    event.tenantId(), ex.getMessage());
        }
    }
}
