package io.github.zuyishinlala.snax.engine;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

/** Each snack has one worker thread with a queue. Callers hand over the work and wait for the result. */
public class WorkerMatchingEngine implements MatchingEngine {

	private final Map<Snack, Worker> workers = new EnumMap<>(Snack.class);

	public WorkerMatchingEngine() {
		for (Snack snack : Snack.values()) {
			ExecutorService thread = Executors.newSingleThreadExecutor(
					Thread.ofPlatform().name("engine-" + snack).daemon().factory());
			workers.put(snack, new Worker(thread, new OrderBook()));
		}
	}

	@Override
	public <T> T withBook(Snack snack, Function<OrderBook, T> work) {
		Worker worker = workers.get(snack);
		Future<T> result = worker.thread().submit(() -> work.apply(worker.book()));
		try {
			return result.get();
		}
		catch (ExecutionException e) {
			if (e.getCause() instanceof RuntimeException cause) {
				throw cause;
			}
			throw new IllegalStateException(e.getCause());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while waiting for the " + snack + " worker", e);
		}
	}

	@Override
	public void close() {
		workers.values().forEach(worker -> worker.thread().close());
	}

	private record Worker(ExecutorService thread, OrderBook book) {
	}

}
