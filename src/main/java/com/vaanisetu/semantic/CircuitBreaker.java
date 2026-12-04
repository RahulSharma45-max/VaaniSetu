
package com.vaanisetu.semantic;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Thread-safe Circuit Breaker with CLOSED, OPEN, and HALF_OPEN states.
 *
 * CLOSED:
 * Requests are allowed. Consecutive failures are counted.
 *
 * OPEN:
 * Requests are rejected until the configured open duration expires.
 *
 * HALF_OPEN:
 * Exactly one request is allowed as a recovery probe.
 * Other concurrent requests are rejected until the probe completes.
 */
public class CircuitBreaker {

    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final int failureThreshold;
    private final long openDurationMs;
    private final Clock clock;

    private State state = State.CLOSED;
    private int consecutiveFailures = 0;
    private Instant openedAt = Instant.EPOCH;

    // Ensures only one recovery probe runs in HALF_OPEN state.
    private boolean probeInFlight = false;

    public CircuitBreaker(int failureThreshold, long openDurationMs, Clock clock) {
        if (failureThreshold < 1) {
            throw new IllegalArgumentException(
                    "failureThreshold must be at least 1");
        }

        if (openDurationMs < 1) {
            throw new IllegalArgumentException(
                    "openDurationMs must be at least 1");
        }

        this.failureThreshold = failureThreshold;
        this.openDurationMs = openDurationMs;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Returns the current state.
     * Automatically transitions OPEN to HALF_OPEN when the wait expires.
     */
    public synchronized State getState() {
        if (state == State.OPEN
                && !clock.instant().isBefore(openedAt.plusMillis(openDurationMs))) {

            state = State.HALF_OPEN;
            probeInFlight = false;
        }

        return state;
    }

    /**
     * Executes an operation if the circuit allows it.
     *
     * In HALF_OPEN, only one operation can run as a recovery probe.
     */
    public <T> T execute(Supplier<T> action) {
        Objects.requireNonNull(action, "action must not be null");

        final boolean recoveryProbe;

        synchronized (this) {
            State current = getState();

            if (current == State.OPEN) {
                throw new IllegalStateException("CIRCUIT_OPEN");
            }

            if (current == State.HALF_OPEN) {
                if (probeInFlight) {
                    throw new IllegalStateException("CIRCUIT_OPEN");
                }

                probeInFlight = true;
                recoveryProbe = true;
            } else {
                recoveryProbe = false;
            }
        }

        try {
            T result = action.get();
            onSuccess(recoveryProbe);
            return result;
        } catch (RuntimeException | Error ex) {
            onFailure(recoveryProbe);
            throw ex;
        }
    }

    /**
     * Handles successful execution.
     *
     * A stale CLOSED-state request must not close a circuit that
     * has already transitioned to OPEN or HALF_OPEN.
     */
    private synchronized void onSuccess(boolean recoveryProbe) {
        if (recoveryProbe) {
            if (state == State.HALF_OPEN && probeInFlight) {
                consecutiveFailures = 0;
                state = State.CLOSED;
                probeInFlight = false;
            }
            return;
        }

        if (state == State.CLOSED) {
            consecutiveFailures = 0;
        }
    }

    /**
     * Handles failed execution.
     */
    private synchronized void onFailure(boolean recoveryProbe) {
        if (recoveryProbe) {
            if (state == State.HALF_OPEN && probeInFlight) {
                state = State.OPEN;
                openedAt = clock.instant();
                probeInFlight = false;
            }
            return;
        }

        // Ignore results from requests that started before the
        // circuit transitioned away from CLOSED.
        if (state != State.CLOSED) {
            return;
        }

        consecutiveFailures++;

        if (consecutiveFailures >= failureThreshold) {
            state = State.OPEN;
            openedAt = clock.instant();
            probeInFlight = false;
        }
    }

    /**
     * Manually resets the circuit.
     */
    public synchronized void reset() {
        consecutiveFailures = 0;
        state = State.CLOSED;
        openedAt = Instant.EPOCH;
        probeInFlight = false;
    }
}
