package com.spandan.llm_gateway_guard;

import org.springframework.stereotype.Service;

import java.time.Instant;

@Service // CORE: business logic layer
public class ChatService {

    private final LlmClient llmClient;
    private final PiiRedactor piiRedactor;
    private final InjectionScorer injectionScorer;
    private final UsageTracker usageTracker;

    public ChatService(LlmClient llmClient, PiiRedactor piiRedactor,
                       InjectionScorer injectionScorer, UsageTracker usageTracker) {
        this.llmClient = llmClient;
        this.piiRedactor = piiRedactor;
        this.injectionScorer = injectionScorer;
        this.usageTracker = usageTracker;
    }

    public ChatResponse chat(String message) {
        String tenantId = TenantContext.getTenantId();

        // CORE 1: scan for injection before touching or redacting the text
        InjectionResult injectionResult = injectionScorer.score(message);
        if (injectionResult.decision() == Decision.BLOCK) {
            // CORE 2: record security block before throwing exception
            usageTracker.record(new UsageEvent(tenantId, Instant.now(), 0, 0, true));
            throw new PromptInjectionException("Prompt injection detected: request blocked");
        }

        // CORE 3: sanitize sensitive PII only on allowed or flagged prompts
        RedactionResult redaction = piiRedactor.redact(message);

        // CORE 4: LLM client only receives safe, sanitized text
        String reply = llmClient.generateReply(redaction.redactedText());

        // CORE 5: track input & output token usage on completed requests
        int inputTokens = TokenEstimator.estimate(redaction.redactedText());
        int outputTokens = TokenEstimator.estimate(reply);
        usageTracker.record(new UsageEvent(tenantId, Instant.now(), inputTokens, outputTokens, false));

        return new ChatResponse(
                reply,
                tenantId,
                redaction.counts(),
                injectionResult.score(),
                injectionResult.decision(),
                injectionResult.matchedRules()
        );
    }
}
