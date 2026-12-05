# Architecture Decisions (`VaaniSetu`)

## ADR-001: Deterministic Java Rules as Source of Truth
- **Decision**: All hard safety policy decisions (`P001`–`P006`) and temporal invariants are evaluated by deterministic Java code. Any LLM/semantic auditor may only add advisory flags.
- **Alternatives considered**: Using an LLM as the primary classifier for policy compliance.
- **Why**: LLMs are non-deterministic, have latency spikes, and can be tricked by prompt injection. Deterministic state machines guarantee reproducible verdicts and zero-latency enforcement for structural invariants.

## ADR-002: Maven `testSourceDirectory` Mapped to `tests/`
- **Decision**: Configured `<testSourceDirectory>${project.basedir}/tests/java</testSourceDirectory>` in `pom.xml`.
- **Alternatives considered**: Keeping tests in `src/test/java` and duplicating or symlinking `tests/`.
- **Why**: Satisfies Yubi's mandatory root `tests/` directory requirement cleanly with standard `mvn test` and zero duplicated test files.

## ADR-003: Strict Version Pinning
- **Decision**: Pinned Spring Boot `3.4.3`, Java `21`, `jqwik` `1.9.2`, Maven plugins (`3.13.0`, `3.5.2`, `3.4.3`), and Docker base images (`maven:3.9.9-eclipse-temurin-21-jammy`, `eclipse-temurin:21.0.5_11-jre-jammy`).
- **Why**: Eliminates non-reproducible builds and satisfies Yubi's zero-`latest` requirement.

## ADR-004: Bounded Queue + Per-Call Reorder Buffer for Ingestion
- **Decision**: Ingested events pass through a bounded `ArrayBlockingQueue` (returning HTTP `429` when full) and a per-`(tenantId, callId)` `TreeMap` reorder buffer (`CallSequenceBuffer`) before rule evaluation.
- **Alternatives considered**: Rejecting out-of-order events immediately or using an unbounded queue.
- **Why**: Bounded queues prevent OOM under traffic bursts (backpressure), and per-call `TreeMap` buffering ensures `AUTH_SUCCESS` / `CONSENT_GIVEN` delivered slightly out-of-order are evaluated in logical `seq` order while stuck events expire to `dead_letters`.

## ADR-005: Tenant Isolation via Composite Keys & Mandatory Query Scoping
- **Decision**: Every DB table (`events`, `violations`, `dead_letters`) has `tenant_id` indexed, `events` enforces a unique `(tenant_id, event_id)` constraint for idempotency, and all `GET` endpoints require `tenantId` (query param or `X-Tenant-Id` header).
- **Why**: Prevents cross-tenant reads and guarantees idempotent event processing per tenant.

## ADR-006: Data-Driven, Versioned YAML Policy Definitions (`P001`–`P006`)
- **Decision**: Policies `P001`–`P006` (id, version, description, severity, enabled flag, ruleType, keywords, transactionTools, remediation) are loaded from `src/main/resources/policies/policies.yml` via Jackson YAML (`PolicyConfigLoader`).
- **Alternatives considered**: Hardcoding policy thresholds and keywords inside Java classes.
- **Why**: Enables auditing policy versions on every emitted violation, toggling policies without code changes, and cleanly separating policy configuration from evaluation logic.

## ADR-007: Runtime Verification Temporal Invariant Monitor
- **Decision**: `TemporalInvariantMonitor` verifies per-call temporal invariants (`INV-P001`, `INV-P002`, `INV-P003`, `INV-P005`, `INV-P006`) and invalid state transitions (`INV-STATE-001`–`004`) on observed traces, independent of `PolicyEngine`.
- **Why**: Even if a YAML policy is toggled or edited, structural temporal invariants and state-machine legality are still enforced at runtime. This is **runtime verification of observed traces**, not a static mathematical proof.

## ADR-008: Additive Semantic Auditing with Fail-Safe Recovery
- **Decision**: Semantic auditing runs behind a `SemanticAuditor` interface and a thread-safe circuit breaker. Semantic findings can add violations but cannot clear, downgrade, or override deterministic policy or invariant violations.
- **Failure behavior**: Auditor failures, timeouts, malformed findings, and an open circuit leave calls marked `AI_AUDIT_PENDING`; deterministic ingestion and safety evaluation continue.
- **Recovery**: Pending calls can be re-audited. Recovery checks for an existing semantic violation before persisting another one, preventing duplicate semantic evidence during partial retries within the application instance.
- **Why**: Keeps deterministic safety decisions independent of model availability and makes recovery safe to retry.
- **Limitation**: The existence-check-and-insert sequence is not a database-level atomic uniqueness guarantee across multiple application instances.

## Phase 6 decisions

1. The evaluation harness uses the existing PolicyEngine rather than duplicating policy logic.
2. Each evaluation scenario receives a fresh CallPolicyState. Events within that scenario share the same state.
3. True-negative calculations use the full event-by-enabled-policy evaluation universe.
4. Development and held-out datasets remain separate. Held-out data is not used for tuning.
5. Adversarial generation is deterministic through a fixed seed and is bounded to five generated scenarios per invocation.
6. P001 normalization is shared by PolicyEngine and P001AuthDisclosureRule to avoid inconsistent matching behavior.
7. The normalizer applies Unicode compatibility normalization, selected Cyrillic lookalike substitutions, a targeted mojibake substitution, and separator removal.
8. Normalization is a targeted mitigation, not a complete Unicode-spoofing defense. Further adversarial coverage is required.
9. Evaluation latency is reported as local policy-evaluation processing time, not end-to-end voice-agent response latency.
10. Perfect metrics on small controlled datasets are not evidence of general production safety accuracy.
## ADR-009: Read-Only, Tenant-Scoped Call Replay

- **Decision**: Provide a replay endpoint that reconstructs a call from persisted events, violations, and audit status. Every repository lookup is scoped by both tenant ID and call ID.
- **Ordering**: Events are returned in logical sequence order using the persisted sequence number.
- **Evidence association**: Violations are associated with their originating event using `violatingEventId`.
- **Alternatives considered**: Re-running the policy engine during replay or returning unscoped call history.
- **Why**: Re-running policies could produce results that differ from the original recorded decision, while tenant-scoped queries prevent cross-tenant disclosure.
- **Limitation**: Replay represents persisted history. Events that were stored but not yet evaluated may appear without violations. Replay is not an independent re-verification or proof that every event was evaluated.

## ADR-010: HTTP Ingestion Benchmark Methodology

**Date:** 2026-12-05

**Status:** Accepted

**Decision:** Use a dedicated Spring Boot integration test to benchmark the ingestion API over HTTP with concurrent clients. Each request submits a unique event, and the test verifies HTTP acceptance and persisted event count.

**Baseline workload:** 500 events with 16 concurrent clients. Two runs produced 267.02 and 260.46 events/second, respectively. Both persisted all 500 events and passed data-integrity assertions.

**Rationale:** Measuring the actual HTTP endpoint exercises more of the ingestion path than an isolated service-level timing test.

**Limitations:** Results are environment-dependent and represent a local test run, not a production capacity or service-level guarantee. The observed p99 latency is notably higher than p95 and should be investigated before making latency guarantees.