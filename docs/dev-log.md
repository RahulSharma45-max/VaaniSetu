# Development Log (`VaaniSetu`)

| Date (IST) | Milestone | Tests & Verification | Result | Commit SHA | Push Status | Issues / Notes |
|---|---|---|---|---|---|---|
| 2026-12-03 | Phase 1: Walking Skeleton | `mvn -B test` (3 tests), Docker build (`vaanisetu:1.0.0`), container `/api/health` + `POST /api/events` smoke test | PASS | `11c2dcc` | Pushed `origin/main` | `make` not installed on Windows PATH; executed `Makefile` steps via PowerShell (`SMOKE_ELAPSED_SEC=5.5s`). Removed `mvn dependency:go-offline` from `Dockerfile` to avoid pulling unused reporting plugins. |
| 2026-12-03 | Phase 2: Ingestion, Ordering, Backpressure & Persistence | `mvn -B test` (11 tests: `IngestionPipelineTest` 8/8 + `P001AuthDisclosureRuleTest` 3/3) | PASS | `d543c3c` | Pushed `origin/main` | Added JPA entities (`events`, `violations`, `dead_letters`), `CallSequenceBuffer`, bounded `ArrayBlockingQueue`, `GlobalExceptionHandler`, and tenant-scoped `GET` APIs. |
| 2026-12-03 | Phase 3: Data-Driven Policy Engine (`P001`–`P006`) | `mvn -B test` (18 tests: `PolicyEngineTest` 7/7 + `IngestionPipelineTest` 8/8 + `P001AuthDisclosureRuleTest` 3/3) | PASS | *Uncommitted* | *Pending user push* | Loaded `P001`–`P006` from `policies.yml`, wired `PolicyEngine` into `IngestionService`, added `GET /api/policies`, and tested safe/violation/edge + enable/version tracking. |
| 2026-12-03 | Phase 4: Temporal Invariant Monitor (`jqwik` & Concurrency) | `mvn -B test` (23 tests: `InvariantPropertyTest` 4x100 tries + `ConcurrencyInvariantTest` + all prior) | PASS | *Uncommitted* | *Pending user push* | Added `TemporalInvariantMonitor` (runtime verification of observed traces), wired into `IngestionService`, verified properties (a)–(d) and 40 parallel multi-tenant calls. |
| 2026-12-05 | Phase 5: Semantic Auditor, Circuit Breaker & Recovery | `mvn -B test` (8 suites, 29 tests; 0 failures, 0 errors, 0 skipped) | PASS | *Uncommitted* | *Pending user push* | Added additive semantic auditing, finding validation, timeout handling, circuit breaker with single HALF_OPEN recovery probe, pending-call recovery, and retry idempotency test. Verified deterministic violations cannot be overridden. |

## Phase 6 — Evaluation harness and adversarial validation

- Implemented a dataset-driven evaluation harness using the real PolicyEngine.
- Added separate development and held-out datasets.
- Added deterministic seeded adversarial scenario generation.
- Added confusion matrix, precision, recall, F1, false-positive rate, per-attack detection rate, and average processing latency.
- Added tests for metric calculations, including deliberately introduced false positives and false negatives.
- Identified two missed P001 keyword-evasion variants in the initial five-case generated adversarial evaluation.
- Added shared SensitiveTextNormalizer and integrated it into both P001 implementations.
- Re-evaluated the same five generated variants: detection improved from 3/5 to 5/5.
- Full regression after normalization: 41 tests passed, 0 failures, 0 errors, 0 skipped.

Evaluation limitations:
- Results are from small, controlled, manually labelled datasets.
- The five generated adversarial cases are not representative of all possible attacks.
- Normalization handles selected Unicode lookalikes and separator insertion, not every possible spoofing or encoding attack.
- Processing latency measures local evaluation processing time, not end-to-end voice-agent response latency.
## Phase 7 — Violation Evidence, Replay API and Dashboard

| Date (IST) | Milestone | Tests & Verification | Result | Commit SHA | Push Status | Issues / Notes |
|---|---|---|---|---|---|---|
| 2026-12-05 | Phase 7: Replay API and Static Dashboard | `ReplayControllerTest` (3/3); full `mvn -B test` (44/44); application smoke test for `/`, `/api/health`, event ingestion and `/api/replay` | PASS | Pending | Pending | Added tenant-scoped read-only replay, sequence-ordered events, event-linked violation evidence, audit status, and a same-origin static dashboard. |

### Phase 7 implementation notes

- Added `GET /api/replay?tenantId=...&callId=...`.
- Supports tenant selection through the `tenantId` query parameter or `X-Tenant-Id` header.
- Retrieves events in sequence order and violations using tenant-and-call-scoped repository queries.
- Attaches recorded violations to their corresponding event using `violatingEventId`.
- Includes stored payloads, violation evidence, policy metadata, remediation, and call audit status.
- Replay reads persisted records only. It does not rerun policy evaluation or modify audit decisions.
- Added a static dashboard at `src/main/resources/static/index.html`, served by Spring Boot at `/`.
- Dashboard uses the same-origin replay API and renders event payloads and evidence without treating stored text as HTML.

## Phase 8: Load Testing and Performance Benchmark (2026-12-05)

- Added `IngestionPerformanceBenchmarkTest` to measure concurrent HTTP ingestion.
- Workload: 500 unique events, 16 concurrent clients, real HTTP requests.
- Run 1: 267.02 events/sec; p50 34.38 ms; p95 60.92 ms; p99 778.17 ms.
- Run 2: 260.46 events/sec; p50 38.28 ms; p95 62.34 ms; p99 727.72 ms.
- Both runs: 500/500 HTTP successes and 500/500 persisted events.
- Data integrity: PASS in both runs.
- Full regression suite: 45 tests, 0 failures, 0 errors, 0 skipped.
- Result: BUILD SUCCESS.
- Limitation: measurements are local, single-process benchmark results and are not a production capacity guarantee.