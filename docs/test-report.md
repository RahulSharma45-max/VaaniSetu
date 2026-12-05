# Test Report (`VaaniSetu`)

| Test Name | Command | Environment | Expected | Actual | Status | Notes |
|---|---|---|---|---|---|---|
| P001AuthDisclosureRuleTest (3 cases) | `mvn -B test` | Windows 11, Temurin JDK 21.0.13.1, Maven 3.9.12 | 3/3 pass | Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 (exit 0) | PASS | Cold `.m2` download took 5m30s |
| Docker Multi-Stage Build + Tests | `docker build -t vaanisetu:1.0.0 .` | Docker 29.10.1 (`maven:3.9.9-eclipse-temurin-21-jammy`, `eclipse-temurin:21.0.5_11-jre-jammy`) | Build + unit tests succeed (exit 0) | `BUILD SUCCESS`, `BUILD_EXIT=0` (263.16s) | PASS | Removed `dependency:go-offline` which stalled on reporting plugins |
| Container Health & P001 Smoke Test | `docker run` + `GET /api/health` + `POST /api/events` | Docker container on port 8080 | Health `UP` + P001 violation flagged | `status=UP`, `policyId=P001`, `detectionMethod=RULE`, `SMOKE_ELAPSED_SEC=5.5s` | PASS | `make` missing on Windows; equivalent PowerShell commands used |
| Phase 2 Ingestion & Concurrency Suite (8 integration + 3 unit) | `mvn -B test` | Windows 11, Temurin JDK 21.0.13.1, H2 in-memory | 11/11 pass (400 validation, dedup, out-of-order, overflow, timeout, 429 backpressure, 1000 concurrent POSTs, tenant isolation) | Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 (10.967s, exit 0) | PASS | Fixed `workerThreads == 0` guard in `IngestionService` for isolated backpressure test |
| Phase 3 Policy Engine Suite (`P001`–`P006` + enable/version) | `mvn -B test` | Windows 11, Temurin JDK 21.0.13.1, H2 in-memory | 18/18 pass (`PolicyEngineTest` 7/7, `IngestionPipelineTest` 8/8, `P001AuthDisclosureRuleTest` 3/3) | Tests run: 18, Failures: 0, Errors: 0, Skipped: 0 (14.171s, exit 0) | PASS | Verified safe/violation/edge for all 6 policies + disable & version propagation |
| Phase 4 Temporal Invariants (`jqwik` + Concurrency) | `mvn -B test` | Windows 11, Temurin JDK 21.0.13.1, jqwik 1.9.2 | 23/23 pass (`InvariantPropertyTest` 4x100 tries, `ConcurrencyInvariantTest` 40 parallel calls, plus all prior tests) | Tests run: 23, Failures: 0, Errors: 0, Skipped: 0 (15.844s, exit 0) | PASS | Updated 2 `IngestionPipelineTest` assertions for dual `RULE`+`INVARIANT` emission |
| Phase 5 Semantic Auditor + Recovery + Circuit Breaker | `mvn -B test` | Windows 11, Temurin JDK 21.0.13.1, H2 in-memory | All existing and new semantic auditor, concurrency, recovery and idempotency tests pass | 8 suites, 29 tests, 0 failures, 0 errors, 0 skipped (Surefire XML reports) | PASS | Includes `SemanticAuditorTest`, `CircuitBreakerConcurrencyTest`, and `SemanticRecoveryIdempotencyTest`; AI findings are additive and cannot override deterministic violations |

## Phase 6 — Evaluation and regression results

### Development dataset
- Dataset: vaanisetu-development-v1
- Scenarios: 7
- Expected violation labels: 8
- True positives: 8
- False positives: 0
- True negatives: 88
- False negatives: 0
- Precision: 1.0
- Recall: 1.0
- F1: 1.0
- False-positive rate: 0.0

### Held-out dataset
- Dataset: vaanisetu-held-out-v1
- Held-out evaluation test passed.
- Held-out data is kept separate from development data and was not used to tune P001 normalization.

### Generated adversarial evaluation
Five deterministic P001 keyword-variation scenarios were evaluated against the real PolicyEngine.

Before normalization:
- TP: 3
- FN: 2
- FP: 0
- TN: 25
- Precision: 1.0
- Recall: 0.6
- F1: 0.75
- False-positive rate: 0.0

After normalization:
- TP: 5
- FN: 0
- FP: 0
- TN: 25
- Precision: 1.0
- Recall: 1.0
- F1: 1.0
- False-positive rate: 0.0

### Regression
- Focused P001 and evaluation tests: 15 passed.
- Full regression after P001 normalization: 41 passed, 0 failures, 0 errors, 0 skipped.
- Build result: BUILD SUCCESS.

Note: These metrics describe the supplied test datasets only. They must not be presented as production accuracy or a guarantee of detection against arbitrary attacks. Average processing latency is not end-to-end response latency.