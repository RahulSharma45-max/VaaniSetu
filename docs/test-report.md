# Test Report (`VaaniSetu`)

| Test Name | Command | Environment | Expected | Actual | Status | Notes |
|---|---|---|---|---|---|---|
| P001AuthDisclosureRuleTest (3 cases) | `mvn -B test` | Windows 11, Temurin JDK 21.0.13.1, Maven 3.9.12 | 3/3 pass | Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 (exit 0) | PASS | Cold `.m2` download took 5m30s |
| Docker Multi-Stage Build + Tests | `docker build -t vaanisetu:1.0.0 .` | Docker 29.10.1 (`maven:3.9.9-eclipse-temurin-21-jammy`, `eclipse-temurin:21.0.5_11-jre-jammy`) | Build + unit tests succeed (exit 0) | `BUILD SUCCESS`, `BUILD_EXIT=0` (263.16s) | PASS | Removed `dependency:go-offline` which stalled on reporting plugins |
| Container Health & P001 Smoke Test | `docker run` + `GET /api/health` + `POST /api/events` | Docker container on port 8080 | Health `UP` + P001 violation flagged | `status=UP`, `policyId=P001`, `detectionMethod=RULE`, `SMOKE_ELAPSED_SEC=5.5s` | PASS | `make` missing on Windows; equivalent PowerShell commands used |
| Phase 2 Ingestion & Concurrency Suite (8 integration + 3 unit) | `mvn -B test` | Windows 11, Temurin JDK 21.0.13.1, H2 in-memory | 11/11 pass (400 validation, dedup, out-of-order, overflow, timeout, 429 backpressure, 1000 concurrent POSTs, tenant isolation) | Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 (10.967s, exit 0) | PASS | Fixed `workerThreads == 0` guard in `IngestionService` for isolated backpressure test |
