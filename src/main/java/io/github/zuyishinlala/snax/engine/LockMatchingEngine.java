package io.github.zuyishinlala.snax.engine;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/** The calling thread does the work itself, holding that snack's lock. */
public class LockMatchingEngine implements MatchingEngine {

	private final Map<Snack, LockedBook> books = new EnumMap<>(Snack.class);

	public LockMatchingEngine() {
		for (Snack snack : Snack.values()) {
			books.put(snack, new LockedBook(new ReentrantLock(), new OrderBook()));
		}
	}

	@Override
	public <T> T withBook(Snack snack, Function<OrderBook, T> work) {
		LockedBook locked = books.get(snack);
		locked.lock().lock();
		try {
			return work.apply(locked.book());
		}
		finally {
			locked.lock().unlock();
		}
	}

	private record LockedBook(Lock lock, OrderBook book) {
	}

}
