# PROGRESS

Project: LLM Gateway Guard
Stack: Java 21, Spring Boot 4, JWT, Kafka, ClickHouse, Docker Compose

## Roadmap
- Week 1: Foundation (Spring Boot app, JWT login, tenant resolution, /chat endpoint to a mock LLM)
- Week 2: Guardrails (PII redaction, prompt-injection scoring, allow/block rules, tests)
- Week 3: Pipeline (events to Kafka, batch consume, store in ClickHouse)
- Week 4: Visibility and polish (usage and cost per tenant, dashboard, Docker Compose, README, diagram)

## Done so far
- Project skeleton generated and running (Spring Boot 4.2.0, Java 21)
- Day 0: Understood project structure (pom.xml, application.properties, Application class). Added `/ping` health endpoint in PingController. Added automated web-layer slice test in PingControllerTest with MockMvc.
- Day 1: Built JWT Tenant Resolution layer without Spring Security using JJWT 0.12.6. Implemented `TenantContext` (ThreadLocal), `JwtAuthFilter` (`OncePerRequestFilter` protecting `/api/**`), and `WhoAmIController` (`GET /api/whoami`). Created automated test suite with 7 test cases in `WhoAmIControllerTest`.
- Day 2: Built Mock LLM Client behind the Strategy Pattern (`LlmClient` interface and `MockLlmClient`), `ChatService` with constructor injection, immutable Java 21 DTO records (`ChatRequest`, `ChatResponse`), `ChatController` (`POST /api/chat`) returning reply + `tenantId`, and `GlobalExceptionHandler` (`@RestControllerAdvice`) returning standardized 400 Bad Request JSON errors. Added 6 new automated tests (`ChatControllerTest`, `MockLlmClientTest`), bringing the total test suite to 15 passing tests.
- Day 3: Built linear-time PII Redaction Guardrail layer before external LLM invocation. Created `RedactionRule` and `RedactionResult` records. Implemented `PiiRules` with `@Bean` configuration for `API_KEY` (`sk-...`), `EMAIL`, and `PHONE` (Indian mobile and international formats) with `@Order` annotations. Built `PiiRedactor` pipeline applying rules sequentially and recording counts. Wired redactor into `ChatService` and `ChatResponse` (`redactions` map), ensuring the LLM client only ever receives sanitized text. Added honest limitations section to `README.md`. Added 15 new tests (`PiiRulesTest`, `PhoneRuleTest`, `ApiKeyRuleTest`, `PiiRedactorTest`, `ChatControllerTest`), bringing total suite to 30 passing tests.
- Day 4: Built Prompt-Injection Risk Scoring Guardrail layer before PII redaction and LLM call. Created `InjectionRule` and `InjectionResult` records, `Decision` enum (`ALLOW`, `FLAG`, `BLOCK`), `PromptNormalizer` (lowercasing, collapsing whitespace, stripping zero-width and control characters), four defensive starter rules in `InjectionRules` (`IGNORE_INSTRUCTIONS`, `REVEAL_SYSTEM_PROMPT`, `ROLE_OVERRIDE`, `DELIMITER_ABUSE`) with balanced weights, `InjectionProperties` with `@ConfigurationProperties` and `@ConfigurationPropertiesScan`, and `InjectionScorer` pipeline capping scores at 100. Wired into `ChatService` with early exit throwing `PromptInjectionException` (mapped to HTTP 403 Forbidden in `GlobalExceptionHandler`) and enriched `ChatResponse` with `riskScore`, `decision`, and `matchedRules`. Added honest limitations in `README.md`. Added 19 new tests across `PromptNormalizerTest`, `IgnoreInstructionsRuleTest`, `InjectionRulesTest`, `InjectionScorerTest`, and `ChatControllerTest`, bringing total suite to 49 passing tests.
- Day 5: Built `TokenEstimator` for fast, zero-memory token estimation using `ceil(characters / 4.0)` (at least 1 token for non-empty text, 0 for null/empty). Added 5 unit tests in `TokenEstimatorTest` (short text, long text, empty, null, single character). Added honest limitations to `README.md`. Total test suite reached 54 passing tests.
- Day 6: Built in-memory thread-safe tenant usage tracking. Created `UsageEvent` and `UsageSummary` immutable Java 21 records. Created `UsageTracker` interface contract. Implemented `InMemoryUsageTracker` with `ConcurrentHashMap` and `AtomicLong` counters. Designed and added 5 unit tests in `InMemoryUsageTrackerTest` (single event, blocked event, tenant isolation, unknown tenant zeroes, and 10-thread concurrency). Broke it on purpose to demonstrate race conditions with non-atomic primitives. Total test suite reached 59 passing tests.
- Day 7: Wired `UsageTracker` into `ChatService` and exposed `GET /api/usage`. Registered `InMemoryUsageTracker` as a Spring `@Component` singleton. Recorded usage on normal requests with redacted input tokens and reply tokens. Recorded security blocks with zero tokens before throwing `PromptInjectionException`. Created `UsageController` reading tenant strictly from `TenantContext` to prevent cross-tenant parameter tampering. Added 5 tests in `UsageControllerTest` (normal chat counts, blocked chat counts, tenant isolation, 401 on missing JWT, zero prompt leakage). Total test suite reached 64 passing tests.
- Day 8: Added pricing configuration and estimated cost calculations. Created `PricingProperties` bound to `gateway.pricing` with `BigDecimal` input and output rates per 1,000 tokens. Implemented `CostCalculator` computing token costs with scale 4 and `RoundingMode.HALF_UP`. Added `estimatedCost` to `UsageSummary` and wired calculation at read-time in `InMemoryUsageTracker`. Added 5 new tests across `CostCalculatorTest` and `UsageControllerTest` (zero tokens, 1000 input tokens, both input and output applied, non-round token half-up rounding, and end-to-end `/api/usage` cost response). Total test suite reached 69 passing tests.
- Day 9 (Consolidation): No new features or code added. Quizzed on shaky topics (`text.length()` + `NullPointerException`, read-time pricing recalculation, and HTTP 400 vs 401 vs 403) and walked through two older files (`JwtAuthFilter.java` and `PiiRedactor.java`). Solid on `null` safety, read-time pricing, and rule ordering (`API_KEY` before `PHONE`); needed one extra round on 400 vs 403 and exact `JwtAuthFilter` details (`substring(7)` and `finally` clearing `TenantContext`).
- Day 10: Set up a single local Apache Kafka broker (`apache/kafka:4.1.2`) in **KRaft mode** (ZooKeeper-free) using `docker-compose.yml` with persistent volume `kafka_data` and listener settings for Windows host access (`localhost:9092`). Created the `usage-events` topic (1 partition), streamed test messages between console producer and consumer PowerShell windows, replayed messages with `--from-beginning`, and tested container stop/start persistence (`without` vs `with --from-beginning`). Documented commands and concepts in `docs/kafka-notes.md`. No Spring/Java code modified today.
- Day 11: Added Spring Boot 4.2.0 Kafka publishing (`spring-boot-starter-kafka` 4.2.0 + Jackson 3 `tools.jackson.databind.json.JsonMapper`). Created `UsageEventPublisher`, `NoOpUsageEventPublisher` (`gateway.kafka.enabled=false` default), and `KafkaUsageEventPublisher` (`enabled=true`, serializing `UsageEvent` with ISO-8601 `Instant` and `tenantId` as key, logging warnings on failure without throwing). Wired `recordAndPublish` into `ChatService` for ALLOW, FLAG, and BLOCK events. Added 5 unit/slice tests in `KafkaUsageEventPublisherTest` (bringing suite to 74 passing tests without needing a broker). Verified live publishing into `usage-events` with `print.key=true`, then broke Kafka on purpose (stopped container and wrong port `localhost:9999`): confirmed `ChatService` still returns `200 OK`, while `KafkaProducer` blocks ~61.3s on default `max.block.ms=60000`.

## Concepts I understand (in my own words)
- Maven builds the project and downloads libraries; Spring Boot sets up the web server.
- `@GetMapping` routes an incoming HTTP GET request to a specific method.
- An assertion compares what the server returned vs what was expected; if they differ, the test will "fail".
- If we forget to clear the `ThreadLocal`, "the data of the previous tenant will be leaked" across reused threads in the pool.
- Public endpoints work because `shouldNotFilter` skips routes that don't start with `/api/` ("ping can be accessed by anyone even without a jwt token").
- The `finally` block is an ironclad contract: "yes it will execute bcoz finally block will execute even if the upper statement fails".
- Separation of concerns: the controller doesn't parse headers "because the verification is already done by authfilter it just need to check for badge and leave it".
- Interface contract: if a class implements an interface without the method, "it will stop completely and throw compilation error".
- Strategy Pattern & Dependency Injection: ChatService depends on the interface "because we are following design strategy where we can change the mockclient but the interface will be same like socket".
- DTO records: "it replaces traditional java boilerplate with clean immutable record".
- Request lifecycle: request flows through "filter controller service client".
- Centralized exception handling: without `@RestControllerAdvice`, "it wont show us the specific error or which controller not working".
- Pre-compiling regex into records: "by storing inside redactionrule we dont need keep passing evrytime a new request comes by using this java compiles once when application reboot".
- Replacing all matches: "it replaces all the email present in message as it scans the complete message and replaces all with our pattern".
- Digit constraints: "6 to 9 means the starting numbers should be from 6 to 9 for india numbers and it ensures 6 to 9 numbers".
- Minimum quantifiers: `{20,}` ignores short abbreviations like `sk-test`, but catches full secret keys and replaces them.
- Rule ordering: `API_KEY` must run before `PHONE` because the "number part" inside an API key could be mistaken for a phone number if phone ran first.
- Pre-call redaction: "th secret would be passed to llmclient otherwise to prevent dataleakge we need make redaction before llmclient.generatereply".
- Breaking tests intentionally: running the LLM before redactor causes `chatEndpoint_redactsEmailAndDoesNotExposeOriginalInReply` to fail because raw secrets leak into the LLM output.
- False negative concept: a detector staying silent and missing real sensitive data like `alice [at] company [dot] com` is a "false negative".
- Enum benefits: "A special Java type with a fixed, strictly enforced set of constant choices (ALLOW, FLAG, BLOCK), preventing invalid typos."
- Target word specificity: `"Please ignore the typos..."` doesn't match `IGNORE_INSTRUCTIONS` "because the target word typos does not match".
- Restricted jailbreak keywords: `ROLE_OVERRIDE` requires specific dangerous keywords like `"developer,dan"`, preventing false alarms on innocent personas like `"math tutor"`.
- Bounded scoring: `Math.min(100, totalScore)` is used "because we need to make sure the score should be between 0 and 100 even if three different rules trigger it strictly bounds to 0 to 100".
- Pre-redaction injection scanning: "because redactor is expensive and we should make sure the prompt message is safe before redacting it".
- Context-aware scoring: Cumulative scoring "reduces false positives by accounting for overall context rather than reacting to isolated keywords".
- Value of normalization: If normalization is removed, uppercase attacks like `"IGNORE ALL RULES"` slip through lowercase regexes undetected with score 0.
- What tokens are and why we estimate: "because it varies depending on the llms we use and generally we estimated and came to calculation that 4 letters or char cost 1 token", saving heavy tokenizer dependencies and latency.
- Floating-point division: Using `4.0` preserves decimals so `Math.ceil()` can round up, whereas integer division `4` truncates decimals and incorrectly rounds down.
- HTTP status codes: 401 Unauthorized means "Who are you?" (missing/bad token); 403 Forbidden means "I know who you are, but you cannot do that" (blocked by injection guardrail); 400 Bad Request means malformed input.
- Interface decoupling: `UsageTracker` acts as a contract so we can swap in Kafka or a database later without changing caller code.
- Thread safety and race conditions: In multi-threaded servers, plain `count++` executes as 3 steps (read, modify, write); colliding threads overwrite each other and lose counts. `AtomicLong` and `ConcurrentHashMap` guarantee thread-safe atomic updates.
- Safe null-handling for missing keys: Querying an unknown tenant safely returns zeroed counters (`UsageSummary.empty()`) instead of throwing NullPointerException.
- Shared bean lifecycle: Marking `InMemoryUsageTracker` with `@Component` ensures a single shared singleton instance, preventing split/lost counts across services and controllers.
- Redacted token billing: Input tokens must be estimated on `redaction.redactedText()` because only the sanitized prompt is actually transmitted to the LLM.
- Pre-throw event recording: Recording security blocks directly before throwing `PromptInjectionException` guarantees blocks are counted without relying on brittle `try/finally` logic that could miscount unrelated exceptions.
- Zero-leakage usage endpoint: `GET /api/usage` resolves tenant strictly from `TenantContext` (derived from signed JWT) rather than request parameters, preventing tenants from snooping on each other. Responses strictly return numeric aggregates with zero prompt or reply text.
- BigDecimal for financial calculations: Primitive `double` causes binary floating-point rounding errors (e.g. `0.1 + 0.2 = 0.30000000000000004`), which accumulate over millions of transactions. `BigDecimal` ensures exact base-10 precision and controlled rounding (`RoundingMode.HALF_UP`).
- Read-time vs write-time pricing trade-off: Computing cost at read time keeps memory fast and lean by storing only raw `AtomicLong` token counts, but changes in configuration retroactively recalculate past totals at the new rate.
- Asymmetric unit test design: Writing tests with unequal input and output token counts prevents accidental bugs (like swapped multipliers) from passing silently.
- Java defensive null checks: Unlike Python which often provides helpful built-ins, invoking methods like `prompt.length()` on `null` crashes with `NullPointerException`, requiring defensive checks.
- `JwtAuthFilter` internals: `authHeader.substring(7)` strips `"Bearer "` and `finally` clears `TenantContext` (`ThreadLocal`) so reused worker threads don't leak previous tenant data.
- Kafka topic vs. partition: "topic is grp of same type of evnts partition is one lane numbered storage" where messages keep their order.
- Kafka advertised listener: "advetised listener is used as business acrd from kafka" handed back after connecting (`localhost:9092` so host Java apps can reach Docker).
- Kafka persistence & offset: Messages survive container stop/start on the Docker disk volume (`kafka_data`); without `--from-beginning` a new consumer waits at the latest offset (0 old messages), while `--from-beginning` rewinds to offset `0`.
- Kafka message key (`tenantId`): Passing `tenantId` as the Kafka key ensures all events for a tenant route to the same partition in chronological order instead of scattering when partitions scale.
- Fail-open telemetry trade-off: Swallowing Kafka failures keeps `POST /api/chat` available (`200 OK`) after the LLM replies, at the cost of losing that `UsageEvent` when the broker is down.
- Conditional Spring beans: `@ConditionalOnProperty` activates only one `UsageEventPublisher` implementation (`NoOpUsageEventPublisher` when `false`, `KafkaUsageEventPublisher` when `true`), preventing `NoUniqueBeanDefinitionException`.

## Concepts I'm still shaky on
- Writing Java methods independently (focusing on Python for coding drills right now; paired on `KafkaUsageEventPublisher` implementation).
- Kafka producer blocking behavior: remembering that even though `KafkaTemplate.send()` returns an async `CompletableFuture`, metadata lookup still blocks up to `max.block.ms` (default 60s) when the broker is unreachable.

## Next up
- Week 3 (Day 12): Kafka consumer / ClickHouse persistence (and optionally reducing `max.block.ms` or offloading publishing off the HTTP thread).
