# Problem 4 – AI Voice Agent Safety & Invariant Verification

**Candidate Name:** Rahul Sharma  
**Institution & Roll Identifier:** VIT-AP | 23BCE7039  
**GitHub Repository Link:** https://github.com/RahulSharma45-max/VaaniSetu  
**Target Commit Hash:** [ab7129caf6d6b372b0b3e55dd0d7188489c57fe2]

## 1. Problem Definition

AI voice agents can handle customer calls, share information and perform actions without human involvement. However, they may sometimes share sensitive information, ignore user permissions or continue an action when they should stop.

The main aim of VaaniSetu is to monitor these voice-agent interactions and detect such problems. It checks events against defined policies and rules, records violations and keeps evidence so that a developer or reviewer can understand what happened during a call.

## 2. Solution Approach with Use Case

Consider a customer calling a bank's AI voice assistant to ask about their account.

1. The voice agent generates events while handling the call.
2. VaaniSetu receives these events through its REST API.
3. It checks the event format, removes duplicates and handles events that arrive out of order.
4. The policy engine checks the events against six defined policies.
5. The invariant monitor checks whether the sequence of actions follows the required rules.
6. If a violation is found, VaaniSetu saves the event and supporting evidence.
7. An additional semantic auditor can identify possible issues, but it cannot remove or override a violation found by the deterministic checks.
8. The reviewer can open the dashboard and replay the call to understand the issue.

I chose this approach because important safety decisions should be based on clear rules rather than depending only on an AI model.

## 3. User Interface Design

I created a simple web dashboard where a reviewer can enter a tenant ID and call ID. It displays the audit status, event count, violation count and call timeline. The reviewer can also inspect the evidence attached to a violation.

The dashboard uses the replay API to show stored information rather than running the checks again.

## 4. System Architecture & Technical Approach

The project is built using Java 21, Spring Boot 3.4.3, Maven and an H2 in-memory database.

Events enter through REST APIs and are processed using a bounded queue and worker threads. A per-call sequence buffer helps handle events that arrive out of order. Event IDs and tenant IDs are used to prevent duplicate processing and keep tenant data separate.

The policy definitions are stored in YAML, while the temporal invariant monitor checks event sequences. The semantic auditor is kept behind an interface and uses a circuit breaker so that a failure in the optional AI check does not stop deterministic safety checks.

## 5. Invariants, Concurrency & Edge Conditions

The main conditions I focused on were:

- Duplicate events should not be processed twice.
- Events should be handled in the correct sequence.
- One tenant should not receive another tenant's event or violation data through tenant-scoped queries.
- Queue limits should prevent unlimited event accumulation.
- Deterministic violations must never be removed by semantic auditing.
- Events and violation evidence should remain available for replay.

I tested duplicate events, out-of-order events, queue pressure, tenant isolation, auditor failures and adversarial text variations. The full automated test suite passed 45 tests.

## 6. Empirical Benchmarks & Performance Metrics

I tested ingestion using 500 events and 16 concurrent clients on Windows 11 with Java 21, Maven, Docker Desktop and H2 in-memory.

In one benchmark run:

- Throughput: 496.38 events per second
- p50 latency: 30.79 ms
- p95 latency: 49.21 ms
- p99 latency: 57.31 ms
- Successful HTTP requests: 500 out of 500
- Persisted events: 500

The evaluation harness also tested development, held-out and generated adversarial scenarios. These are controlled test results, not a claim of proven performance at 100,000 daily calls.

## 7. Trade-Off Analysis & Scalability Limits

I used an in-memory queue because it is simple and fast for the current version. H2 also makes local setup and testing easier. However, these choices limit long-term storage and scaling across multiple application instances.

At 10 times the current workload, the queue, database writes and worker capacity would need attention. My proposed next step would be to use Kafka for event delivery, PostgreSQL for persistent storage and multiple worker instances for parallel processing. This is a future improvement, not part of the current implementation.

## 8. AI Assistance Audit Log

I used ChatGPT during development for help with code, debugging, test cases and documentation.

One issue occurred when a test class was placed inside the main application source folder. Maven could not find the test-only dependencies there. I checked the build error, moved the class into the separate `tests/java` folder and ran the tests again successfully.

The project also includes an optional Gemini integration, but I did not use Gemini as a development assistant or verify a live Gemini API call.
