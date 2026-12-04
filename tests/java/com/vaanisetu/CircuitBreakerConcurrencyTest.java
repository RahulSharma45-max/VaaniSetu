
package com.vaanisetu;

import com.vaanisetu.semantic.CircuitBreaker;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CircuitBreakerConcurrencyTest {

  @Test
  void allowsOnlyOneConcurrentHalfOpenRecoveryProbe() throws Exception {
    CircuitBreaker breaker = new CircuitBreaker(
        1,
        10,
        Clock.systemUTC());

    // First failure opens the circuit.
    assertThrows(
        IllegalStateException.class,
        () -> breaker.execute(() -> {
          throw new IllegalStateException("AUDITOR_FAILURE");
        }));

    assertEquals(CircuitBreaker.State.OPEN, breaker.getState());

    // Wait until the circuit is allowed to enter HALF_OPEN.
    Thread.sleep(30);

    CountDownLatch probeStarted = new CountDownLatch(1);
    CountDownLatch releaseProbe = new CountDownLatch(1);

    ExecutorService executor = Executors.newSingleThreadExecutor();

    try {
      Future<String> probe = executor.submit(() -> breaker.execute(() -> {
        probeStarted.countDown();

        try {
          if (!releaseProbe.await(2, TimeUnit.SECONDS)) {
            throw new IllegalStateException(
                "PROBE_TEST_TIMEOUT");
          }
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException(
              "PROBE_INTERRUPTED",
              ex);
        }

        return "RECOVERED";
      }));

      // Wait until the first request has entered HALF_OPEN.
      assertTrue(
          probeStarted.await(2, TimeUnit.SECONDS),
          "The recovery probe did not start");

      assertEquals(
          CircuitBreaker.State.HALF_OPEN,
          breaker.getState());

      // A second request must be rejected while the probe is running.
      IllegalStateException exception = assertThrows(
          IllegalStateException.class,
          () -> breaker.execute(() -> "SECOND_REQUEST"));

      assertEquals("CIRCUIT_OPEN", exception.getMessage());

      // Release the first recovery probe.
      releaseProbe.countDown();

      assertEquals(
          "RECOVERED",
          probe.get(2, TimeUnit.SECONDS));

      // Successful recovery should close the circuit.
      assertEquals(
          CircuitBreaker.State.CLOSED,
          breaker.getState());

    } finally {
      releaseProbe.countDown();
      executor.shutdownNow();
    }
  }
}
