# VaaniSetu

Runtime Safety & Invariant Auditor for AI Voice Agents (Yubi Engineering Campus Challenge, Problem 4).

## Overview
VaaniSetu continuously audits autonomous voice-agent conversation events against versioned safety policies (`P001`–`P006`) and per-call temporal invariants, producing structured violation records with evidence traces and replayable timelines.

## Architecture Principles
- **Deterministic-first**: Deterministic Java rules and temporal invariants make all safety decisions.
- **Additive semantic layer**: The semantic auditor (offline deterministic mock by default, optional Gemini adapter behind a circuit breaker) can only add flags and can never clear or downgrade a deterministic violation.
- **Tenant isolation**: Every event, state entry, and violation is keyed and queried by `tenant_id`.
- **No silent drops**: Invalid or stuck events are routed to a dead-letter table with a reason.

## Tech Stack (Strictly Pinned)
- Java `21` (Eclipse Temurin)
- Spring Boot `3.4.3` (Web, Data JPA, Validation)
- H2 Database (via Spring Boot `3.4.3` BOM)
- JUnit 5, Mockito, jqwik `1.9.2`
- Docker (`maven:3.9.9-eclipse-temurin-21-jammy`, `eclipse-temurin:21.0.5_11-jre-jammy`)

## Quick Start
```bash
make test
make run
make down
```

## API Summary (Phase 1)
- `GET /api/health` — Service health status (`200 OK`)
- `POST /api/events` — Ingest a voice-agent event and evaluate deterministic policies

## Documentation
- [Architecture Decisions](docs/decisions.md)
- [Development Log](docs/dev-log.md)
- [Test Report](docs/test-report.md)
- [AI Audit Log](docs/ai-audit-log.md)
