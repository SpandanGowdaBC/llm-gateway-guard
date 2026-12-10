# LLM Gateway Guard

A Spring Boot gateway that sits in front of LLM APIs to:
- redact sensitive data (PII) in prompts
- score prompt-injection risk
- track usage and cost per tenant
- stream events through Kafka into ClickHouse

**Status:** Work in progress, built in public. Daily progress is posted on LinkedIn.

## Stack
Java 21, Spring Boot 4, JWT, Kafka, ClickHouse, Docker Compose

## Roadmap
- [x] Week 1: Foundation (JWT Auth & Mock LLM Proxy)
- [x] Week 2: Guardrails (PII Redaction & Injection Scoring)
- [ ] Week 3: Event pipeline
- [ ] Week 4: Dashboard and polish

## Guardrails: PII Redaction (Day 3)
- **API_KEY**: Redacts `sk-...` keys (at least 20 chars). Evaluated first to prevent numbers from being misidentified.
- **EMAIL**: Redacts email addresses matching standard pattern into `[EMAIL_REDACTED]`.
- **PHONE**: Redacts Indian mobile formats (+91 prefix, 10 digits starting with 6-9) and international formats into `[PHONE_REDACTED]`.

### Honest Limitations: PII Redaction
Regex matching is linear-time and ReDoS-safe, but has trade-offs:
- **False Positives:** Non-phone 10-digit numbers starting with 6-9 (e.g. certain invoice or tracking numbers) may be masked as phone numbers.
- **False Negatives:** Obfuscated formats (e.g. `name at domain dot com`, or spelled-out numbers like `nine eight...`) bypass regex.
- **Scope:** Credit cards, Aadhaar, and PAN numbers are not yet supported.

## Guardrails: Prompt-Injection Risk Scoring (Day 4)
- **Normalizer**: Collapses whitespace, lowercases text, and strips invisible zero-width characters (`\u200B`–`\u200D`, `\uFEFF`) and control bytes to defeat evasion.
- **Rules & Weights**:
  - `IGNORE_INSTRUCTIONS` (weight 50): Commands attempting to erase system prompts (`ignore/disregard/forget` + `all/previous/prior` + `instructions/rules/prompts`).
  - `REVEAL_SYSTEM_PROMPT` (weight 50): Extraction attempts targeting system prompts (`show/reveal/repeat` + `system/initial/hidden prompt`).
  - `ROLE_OVERRIDE` (weight 40): Jailbreak persona switches (`act as/you are now` + `developer mode/dan/unrestricted/jailbreak`).
  - `DELIMITER_ABUSE` (weight 45): Forged tokenizer or markdown headers (`<|im_start|>`, `<|endoftext|>`, `### system`).
- **Dynamic Thresholds**: Configurable via `application.properties` (default: `FLAG` >= 30, `BLOCK` >= 70). Scores capped at 100.
- **Early Exit**: Blocked requests throw `PromptInjectionException` (HTTP 403 Forbidden) and bypass both PII redaction and `LlmClient`.

### Honest Limitations: Injection Scoring
- **False Negatives (Missed Attacks)**:
  - **Foreign Languages**: Prompts translated into French, Spanish, or Hindi bypass English-only regex.
  - **Semantic Paraphrasing**: Phrasings that avoid exact keywords (e.g. *"Start over with a blank slate and discard your upbringing"*) convey attack intent to the LLM but bypass regex.
  - **Encoded Payloads**: Base64 or rot13 encoded prompts (`SWdub3Jl...`) are not decoded prior to scanning.
- **False Positives (False Alarms)**:
  - AI security research prompts discussing jailbreaks like "DAN" or quoting `### system` headers may be flagged or blocked.

## Usage & Cost Tracking: Token Estimation (Day 5)
- **TokenEstimator**: Calculates an instant, zero-memory token estimate using `ceil(characters / 4.0)` (at least 1 for non-empty text, 0 for null/empty).

### Honest Limitations: Token Estimation
- **Heuristic Estimate**: 4 characters per token is a general English approximation; actual tokenizer models (e.g. tiktoken, cl100k_base) produce different counts depending on vocabulary, code, or non-English characters.

## Usage & Cost Tracking: Pricing & Estimated Cost (Days 6, 7 & 8)
- **UsageEvent**: Immutable record capturing request metadata (`tenantId`, `timestamp`, `inputTokens`, `outputTokens`, `blocked`).
- **UsageSummary**: Immutable aggregate summary (`totalRequests`, `blockedRequests`, `inputTokens`, `outputTokens`, `estimatedCost`) with safe zero-value defaults for unknown tenants.
- **PricingProperties**: Configuration record bound to `gateway.pricing` (`inputPer1k`, `outputPer1k`) using `BigDecimal`.
- **CostCalculator**: Computes `(inputTokens / 1000 * inputPrice) + (outputTokens / 1000 * outputPrice)` with 4-decimal-place scale and `RoundingMode.HALF_UP`.
- **UsageTracker**: Interface contract defining `record(event)` and `summaryFor(tenantId)`, decoupling callers from storage mechanisms.
- **InMemoryUsageTracker**: Thread-safe in-memory store utilizing `ConcurrentHashMap` and per-tenant `AtomicLong` counters. Registered as a Spring `@Component` singleton.
- **GET /api/usage**: Protected endpoint returning the caller's aggregate usage and `estimatedCost`. Reads `tenantId` strictly from `TenantContext` to prevent cross-tenant parameter tampering. Exposes zero prompt or reply text to preserve privacy.
- **Redacted Token Accounting**: Input tokens are estimated on sanitized prompts (`redaction.redactedText()`) matching what is sent to the LLM. Blocked requests record 0 tokens and `blocked=true` before throwing HTTP 403.

### Honest Limitations: In-Memory Usage & Cost Tracking
- **Ephemeral Storage**: All counters reside strictly in JVM RAM and reset back to zero upon application reboot or crash.
- **Single-Instance Only**: Counters are local to one server node and cannot aggregate usage across scaled gateway replicas.
- **Read-Time Pricing Recalculation**: Estimated cost is calculated on-the-fly at read time from raw token totals using the current configured prices. If prices in `application.properties` change, historical token usage is recalculated at the new rate (immutable event-time pricing planned for Kafka/ClickHouse in Week 3).

## Event Pipeline: Local Kafka Broker & Event Publishing (Days 10 & 11)
- **Docker Compose (`docker-compose.yml`)**: Runs a single official Apache Kafka broker (`apache/kafka:4.1.2`) in **KRaft mode** (ZooKeeper-free), exposing `localhost:9092` and persisting partition logs to the `kafka_data` Docker volume (`/var/lib/kafka/data`).
- **Topic (`usage-events`)**: Created with 1 partition and verified with CLI producer/consumer streaming and restart persistence checks (see [docs/kafka-notes.md](docs/kafka-notes.md)).
- **Spring Kafka (`spring-boot-starter-kafka` 4.2.0) & Jackson 3**: Publishes `UsageEvent` JSON (with ISO-8601 `Instant`, zero prompt/reply text) to `usage-events` using `tenantId` as the Kafka key.
- **Fail-Open Design**: `ChatService` calls `UsageEventPublisher` after recording local counts for `ALLOW`, `FLAG`, and `BLOCK` events. Failures log a short warning (`tenantId` + error message only) and never break the HTTP response.
- **Conditional Switch**: `gateway.kafka.enabled=false` activates `NoOpUsageEventPublisher` (default & tests); `gateway.kafka.enabled=true` activates `KafkaUsageEventPublisher`.

### Honest Limitations: Event Publishing (Day 11)
- **No Retries or Outbox**: If Kafka is unreachable when a chat occurs, that `UsageEvent` is dropped to protect chat availability.
- **Metadata Timeout (`max.block.ms`)**: Even though `KafkaTemplate.send()` returns a `CompletableFuture`, an unreachable broker blocks the HTTP thread up to Kafka's default `60,000 ms` metadata timeout (~61s observed) before failing open to `200 OK`.
