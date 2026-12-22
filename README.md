# LLM Gateway Guard

A Spring Boot gateway that sits in front of LLM APIs to:
- redact sensitive data (PII) in prompts
- score prompt-injection risk
- track usage and cost per tenant
- stream events through Kafka into ClickHouse

**Status:** Local engineering demo; the LLM provider is mocked. See the verification instructions below.

## Stack
Java 21, Spring Boot 4, JWT, Kafka, ClickHouse, Docker Compose

## Roadmap
- [x] Week 1: Foundation (JWT Auth & Mock LLM Proxy)
- [x] Week 2: Guardrails (PII Redaction & Injection Scoring)
- [x] Week 3: Event pipeline implementation
- [x] Week 4: Local test console and verification scripts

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
- **No Durable Producer Outbox**: If Kafka is unreachable when a chat occurs, that `UsageEvent` is dropped to protect chat availability.
- **Metadata Timeout (`max.block.ms`)**: Day 11 observed approximately 61 seconds of blocking when Kafka was unreachable. The current configuration bounds this wait to 1,000 ms, but this is still not a fully nonblocking producer.

## Final local demo: durable usage + dashboard

`POST /api/chat` checks a JWT, scores injection risk, redacts PII, invokes the mock LLM, and records usage. Kafka receives metadata only; its consumer writes the event, Kafka position, and estimated cost to ClickHouse. The producer records an estimated cost at event time using configured sample rates. Legacy events with no cost are priced on ingestion. The persisted summary groups by Kafka topic, partition and offset so replay of a position does not inflate the totals.

The original `GET /api/usage` is a current-process snapshot. `GET /api/usage/persisted` uses the authenticated tenant and returns ClickHouse aggregates only when persistence is enabled. A database problem returns 503 rather than a misleading zero. Records may lag in-memory totals because delivery is asynchronous.

### Run locally

Requirements: Java 21, Python 3, Docker and Docker Compose. From the repository root:

```powershell
docker compose up -d --wait
docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --if-not-exists --topic usage-events --partitions 1 --replication-factor 1
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--gateway.kafka.enabled=true --gateway.clickhouse.enabled=true"
```

On macOS/Linux, replace the wrapper command with `bash mvnw`. In another terminal:

```powershell
python scripts/demo_token.py demo
python scripts/check_gateway.py
```

Open http://localhost:8080/ and paste the generated token. Use the built-in example prompts, then refresh usage to compare process counters with persisted counters. To check tenant isolation, generate a second token with a different tenant name.

### Verification and limitations

- CI configuration runs the original and new unit tests, starts Kafka/ClickHouse with Compose, and runs a live smoke test with synthetic data. Use the actual workflow result, not a claim in this README, to judge verification.
- The dashboard does not generate or store JWTs. The local demo has a known default signing secret for development. Do not expose it on the public internet; set an independent strong JWT secret and database credentials outside local use.
- LLM responses are deliberately mocked; no provider credentials or costs are required. The regex scorer and redactor are educational guardrails, not a complete security solution.
- Kafka publisher failures can still lose telemetry (no durable outbox). Storage failures retry; malformed events are skipped. Deduplication assumes stable topic/partition/offset identity; do not reuse offsets by recreating Kafka topics while retaining historical ClickHouse data. The local single-broker/database stack is not highly available.
- In-memory pricing is recalculated using current configuration; persisted costs reflect the producer's event-time sample rate (legacy events: ingestion-time calculation). Costs are estimates, not invoices.
- Run `docker compose down` to stop the services and keep the local volumes.
