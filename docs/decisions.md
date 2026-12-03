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
