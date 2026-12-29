package io.github.zuyishinlala.snax;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Remembers a slow answer for a short while, so many open pages cost no more than one. While one caller gets a new answer,
 * the others are given the old one instead of waiting.
 */
public class Recent<T> {

	private final Supplier<T> work;

	private final Duration maxAge;

	private final Clock clock;

	private final ReentrantLock working = new ReentrantLock();

	private volatile Answer<T> latest;

	public Recent(Supplier<T> work, Duration maxAge, Clock clock) {
		this.work = work;
		this.maxAge = maxAge;
		this.clock = clock;
	}

	public T get() {
		Answer<T> known = latest;
		if (isFresh(known)) {
			return known.value();
		}
		if (known == null) {
			working.lock();
		}
		else if (!working.tryLock()) {
			return known.value();
		}
		try {
			if (!isFresh(latest)) {
				T value = work.get();
				latest = new Answer<>(value, clock.instant());
			}
			return latest.value();
		}
		finally {
			working.unlock();
		}
	}

	private boolean isFresh(Answer<T> answer) {
		return answer != null && clock.instant().isBefore(answer.readyAt().plus(maxAge));
	}

	private record Answer<T>(T value, Instant readyAt) {
	}

}
