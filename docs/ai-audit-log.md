# AI Assistance Audit Log

This log truthfully records instances where AI-generated code or configuration was wrong, how it was discovered, the fix applied, and the regression test added.

## Incident 1: Test class placed in production source directory
- **Issue**: `SemanticRecoveryIdempotencyTest.java` was initially created under `src/main/java/com/vaanisetu/`.
- **Detection**: Maven attempted to compile the test as production code and failed because JUnit and Spring Boot test dependencies are available only on the test classpath.
- **Fix**: Moved the test to `tests/java/com/vaanisetu/`, the configured Maven test source directory.
- **Regression verification**: `mvn -B "-Dtest=SemanticRecoveryIdempotencyTest" test` and the full `mvn -B test` both completed successfully.
- **Lesson**: New test classes must be created under `tests/java/`, not `src/main/java/`.
