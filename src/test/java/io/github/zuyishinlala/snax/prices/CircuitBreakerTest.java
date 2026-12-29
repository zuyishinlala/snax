package io.github.zuyishinlala.snax.prices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.github.zuyishinlala.snax.prices.CircuitBreaker.State;

class CircuitBreakerTest {

	private static final int FAILURES_TO_OPEN = 3;

	private static final Duration OPEN_FOR = Duration.ofSeconds(10);

	private final FakeClock clock = new FakeClock();

	private final CircuitBreaker breaker = new CircuitBreaker("test", FAILURES_TO_OPEN, OPEN_FOR, clock);

	@Test
	void opensAfterEnoughFailuresInARowAndThenStopsCalling() {
		fail(FAILURES_TO_OPEN - 1);
		assertThat(breaker.state()).isEqualTo(State.CLOSED);
		fail(1);
		assertThat(breaker.state()).isEqualTo(State.OPEN);

		assertRefused();
	}

	@Test
	void oneSuccessStartsTheCountAgain() {
		fail(FAILURES_TO_OPEN - 1);
		breaker.call(() -> "fine");
		fail(FAILURES_TO_OPEN - 1);

		assertThat(breaker.state()).isEqualTo(State.CLOSED);
	}

	@Test
	void staysOpenUntilTheWaitIsOver() {
		fail(FAILURES_TO_OPEN);

		clock.pass(OPEN_FOR.minusMillis(1));
		assertRefused();
		clock.pass(Duration.ofMillis(1));
		assertThat(breaker.call(() -> "fine")).isEqualTo("fine");
		assertThat(breaker.state()).isEqualTo(State.CLOSED);
	}

	@Test
	void failedTrialOpensItForAnotherFullWait() {
		fail(FAILURES_TO_OPEN);
		clock.pass(OPEN_FOR);

		fail(1);

		assertThat(breaker.state()).isEqualTo(State.OPEN);
		clock.pass(OPEN_FOR.minusMillis(1));
		assertRefused();
	}

	@Test
	void slowCallFromBeforeItOpenedChangesNothingWhenItFinallyFails() {
		assertThatExceptionOfType(ServiceDownException.class).isThrownBy(() -> breaker.call(() -> {
			fail(FAILURES_TO_OPEN);
			clock.pass(OPEN_FOR);
			breaker.call(() -> "the trial works");
			fail(FAILURES_TO_OPEN - 1);
			throw new ServiceDownException();
		}));

		assertThat(breaker.state()).isEqualTo(State.CLOSED);
	}

	@Test
	void slowCallFromBeforeItOpenedDoesNotCloseItWhenItFinallyWorks() {
		breaker.call(() -> {
			fail(FAILURES_TO_OPEN);
			return "too late";
		});

		assertThat(breaker.state()).isEqualTo(State.OPEN);
	}

	@Test
	void onlyOneOfManyThreadsGetsThroughWhenHalfOpen() throws Exception {
		int threads = 50;
		fail(FAILURES_TO_OPEN);
		clock.pass(OPEN_FOR);
		AtomicInteger calls = new AtomicInteger();
		CountDownLatch refused = new CountDownLatch(threads - 1);

		inThreads(threads, () -> {
			try {
				breaker.call(() -> {
					calls.incrementAndGet();
					return await(refused);
				});
			}
			catch (CircuitOpenException e) {
				refused.countDown();
			}
		});

		assertThat(calls).hasValue(1);
		assertThat(refused.getCount()).isZero();
		assertThat(breaker.state()).isEqualTo(State.CLOSED);
	}

	@Test
	void failuresInManyThreadsAreAllCounted() throws Exception {
		int threads = 200;
		CircuitBreaker patient = new CircuitBreaker("patient", threads, OPEN_FOR, clock);

		inThreads(threads - 1, () -> failOnce(patient));
		assertThat(patient.state()).isEqualTo(State.CLOSED);
		failOnce(patient);
		assertThat(patient.state()).isEqualTo(State.OPEN);
	}

	private void fail(int times) {
		for (int i = 0; i < times; i++) {
			failOnce(breaker);
		}
	}

	private static void failOnce(CircuitBreaker breaker) {
		assertThatExceptionOfType(ServiceDownException.class).isThrownBy(() -> breaker.call(() -> {
			throw new ServiceDownException();
		}));
	}

	private void assertRefused() {
		AtomicInteger calls = new AtomicInteger();
		assertThatExceptionOfType(CircuitOpenException.class).isThrownBy(() -> breaker.call(calls::incrementAndGet));
		assertThat(calls).hasValue(0);
	}

	private static boolean await(CountDownLatch latch) {
		try {
			return latch.await(10, TimeUnit.SECONDS);
		}
		catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void inThreads(int count, Runnable work) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService threads = Executors.newFixedThreadPool(count)) {
			var running = IntStream.range(0, count).mapToObj(i -> threads.submit(() -> {
				await(start);
				work.run();
			})).toList();
			start.countDown();
			for (var thread : running) {
				thread.get();
			}
		}
	}

	private static class ServiceDownException extends RuntimeException {
	}

}
