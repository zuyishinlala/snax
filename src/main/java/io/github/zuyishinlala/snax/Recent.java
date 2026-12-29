package io.github.zuyishinlala.snax;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

/** Remembers a slow answer for a short while, so many open pages cost no more than one. */
public class Recent<T> {

	private final Supplier<T> work;

	private final Duration maxAge;

	private final Clock clock;

	private T answer;

	private Instant askedAt;

	public Recent(Supplier<T> work, Duration maxAge, Clock clock) {
		this.work = work;
		this.maxAge = maxAge;
		this.clock = clock;
	}

	public synchronized T get() {
		Instant now = clock.instant();
		if (askedAt == null || !now.isBefore(askedAt.plus(maxAge))) {
			answer = work.get();
			askedAt = now;
		}
		return answer;
	}

}
