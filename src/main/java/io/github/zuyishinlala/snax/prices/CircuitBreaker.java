package io.github.zuyishinlala.snax.prices;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stops calling a service that keeps failing. After enough failures in a row it opens and refuses every call. Once it has
 * been open for a while, it lets one call through: if that works it closes, and if it fails it opens again.
 */
public class CircuitBreaker {

	private static final Logger log = LoggerFactory.getLogger(CircuitBreaker.class);

	public enum State {
		CLOSED, OPEN, HALF_OPEN
	}

	private final String name;

	private final int failuresToOpen;

	private final Duration openFor;

	private final Clock clock;

	private State state = State.CLOSED;

	private int failuresInARow;

	private Instant openedAt;

	/** Goes up with every change of state, so a slow call that began in an earlier state can't affect this one. */
	private long period;

	public CircuitBreaker(String name, int failuresToOpen, Duration openFor, Clock clock) {
		this.name = name;
		this.failuresToOpen = failuresToOpen;
		this.openFor = openFor;
		this.clock = clock;
	}

	/** The work runs outside the lock, so a slow call never holds up the others. */
	public <T> T call(Supplier<T> work) {
		long startedIn = enter();
		T result;
		try {
			result = work.get();
		}
		catch (RuntimeException | Error e) {
			failed(startedIn);
			throw e;
		}
		succeeded(startedIn);
		return result;
	}

	public synchronized State state() {
		return state;
	}

	private synchronized long enter() {
		if (state == State.OPEN && !clock.instant().isBefore(openedAt.plus(openFor))) {
			changeTo(State.HALF_OPEN);
			return period;
		}
		if (state != State.CLOSED) {
			throw new CircuitOpenException(name);
		}
		return period;
	}

	private synchronized void succeeded(long startedIn) {
		if (startedIn != period) {
			return;
		}
		failuresInARow = 0;
		if (state == State.HALF_OPEN) {
			changeTo(State.CLOSED);
		}
	}

	private synchronized void failed(long startedIn) {
		if (startedIn != period) {
			return;
		}
		failuresInARow++;
		if (state == State.HALF_OPEN || failuresInARow >= failuresToOpen) {
			openedAt = clock.instant();
			changeTo(State.OPEN);
		}
	}

	private void changeTo(State next) {
		log.info("Circuit breaker for {}: {} -> {}", name, state, next);
		state = next;
		failuresInARow = 0;
		period++;
	}

}
