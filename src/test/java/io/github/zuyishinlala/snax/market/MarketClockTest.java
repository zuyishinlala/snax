package io.github.zuyishinlala.snax.market;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import io.github.zuyishinlala.snax.IntegrationTest;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class MarketClockTest extends IntegrationTest {

	@Autowired
	MarketClock clock;

	@Autowired
	TransactionTemplate transaction;

	@Test
	void ordersThatArriveWhileTheDayIsEndingWaitForTheNextDay() throws Exception {
		CountDownLatch firstOrderHasTheDay = new CountDownLatch(1);
		CountDownLatch finishFirstOrder = new CountDownLatch(1);
		try (ExecutorService threads = Executors.newFixedThreadPool(3)) {
			try {
				Future<LocalDate> firstOrder = threads.submit(() -> transaction.execute(status -> {
					LocalDate today = clock.holdToday();
					firstOrderHasTheDay.countDown();
					await(finishFirstOrder);
					return today;
				}));
				await(firstOrderHasTheDay);
				Future<LocalDate> nextDay = threads.submit(clock::startNextDay);
				waitUntil("the day to be waiting for the first order", () -> waitingForALock() == 1);

				Future<LocalDate> secondOrder = threads.submit(() -> transaction.execute(status -> clock.holdToday()));
				waitUntil("the second order to wait or finish", () -> secondOrder.isDone() || waitingForALock() == 2);
				finishFirstOrder.countDown();

				assertThat(firstOrder.get()).isEqualTo(FIRST_DAY);
				assertThat(nextDay.get()).isEqualTo(FIRST_DAY.plusDays(1));
				assertThat(secondOrder.get()).isEqualTo(FIRST_DAY.plusDays(1));
			}
			finally {
				finishFirstOrder.countDown();
			}
		}
	}

	private long waitingForALock() {
		return count("pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'");
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

}
