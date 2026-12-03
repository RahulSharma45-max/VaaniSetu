# Development Log (`VaaniSetu`)

| Date (IST) | Milestone | Tests & Verification | Result | Commit SHA | Push Status | Issues / Notes |
|---|---|---|---|---|---|---|
| 2026-12-03 | Phase 1: Walking Skeleton | `mvn -B test` (3 tests), Docker build (`vaanisetu:1.0.0`), container `/api/health` + `POST /api/events` smoke test | PASS | `11c2dcc` | Pushed `origin/main` | `make` not installed on Windows PATH; executed `Makefile` steps via PowerShell (`SMOKE_ELAPSED_SEC=5.5s`). Removed `mvn dependency:go-offline` from `Dockerfile` to avoid pulling unused reporting plugins. |
| 2026-12-03 | Phase 2: Ingestion, Ordering, Backpressure & Persistence | `mvn -B test` (11 tests: `IngestionPipelineTest` 8/8 + `P001AuthDisclosureRuleTest` 3/3) | PASS | *Pending commit* | *Pending* | Added JPA entities (`events`, `violations`, `dead_letters`), `CallSequenceBuffer`, bounded `ArrayBlockingQueue`, `GlobalExceptionHandler`, and tenant-scoped `GET` APIs. |
