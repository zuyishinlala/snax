package io.github.zuyishinlala.snax;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import io.github.zuyishinlala.snax.prices.FakeClock;

class RecentTest {

	private static final Duration MAX_AGE = Duration.ofSeconds(2);

	private final FakeClock clock = new FakeClock();

	private final AtomicInteger timesWorked = new AtomicInteger();

	@Test
	void answerIsKeptUntilItIsTooOld() {
		Recent<Integer> recent = new Recent<>(timesWorked::incrementAndGet, MAX_AGE, clock);

		assertThat(recent.get()).isEqualTo(1);
		clock.pass(Duration.ofMillis(1_999));
		assertThat(recent.get()).isEqualTo(1);
		clock.pass(Duration.ofMillis(1));
		assertThat(recent.get()).isEqualTo(2);
	}

	@Test
	void answerThatTookLongerThanItsMaxAgeIsStillKept() {
		Recent<Integer> recent = new Recent<>(() -> {
			clock.pass(Duration.ofSeconds(3));
			return timesWorked.incrementAndGet();
		}, MAX_AGE, clock);

		recent.get();

		assertThat(recent.get()).isEqualTo(1);
	}

	@Test
	void nobodyWaitsWhileSomeoneElseGetsANewAnswer() throws Exception {
		CountDownLatch working = new CountDownLatch(1);
		CountDownLatch finish = new CountDownLatch(1);
		Recent<Integer> recent = new Recent<>(() -> {
			int time = timesWorked.incrementAndGet();
			if (time == 2) {
				working.countDown();
				await(finish);
			}
			return time;
		}, MAX_AGE, clock);
		recent.get();
		clock.pass(MAX_AGE);

		try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
			Future<Integer> first = threads.submit(recent::get);
			await(working);
			Future<Integer> second = threads.submit(recent::get);
			try {
				assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo(1);
			}
			finally {
				finish.countDown();
			}
			assertThat(first.get()).isEqualTo(2);
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

}
