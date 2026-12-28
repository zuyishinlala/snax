package io.github.zuyishinlala.snax.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.function.Supplier;

/** Run it with the command in docs/benchmarks.md. It isn't a test, so the build skips it. */
class EngineBenchmark {

	private static final int ORDERS = 400_000;

	private static final int WARM_UP_ROUNDS = 3;

	private static final int MEASURED_ROUNDS = 7;

	private static final long SEED = 42;

	public static void main(String[] args) throws Exception {
		System.out.printf("Java %s, %d processors, %,d requests a round, median of %d rounds after %d warm-up rounds%n",
				Runtime.version(), Runtime.getRuntime().availableProcessors(), ORDERS, MEASURED_ROUNDS, WARM_UP_ROUNDS);
		System.out.println("| Threads | Engine | Median requests/s | Slowest round | Fastest round |");
		System.out.println("| --- | --- | --- | --- | --- |");
		for (int threads : new int[] { 1, 4, 8 }) {
			measure("Lock", LockMatchingEngine::new, threads);
			measure("Worker", WorkerMatchingEngine::new, threads);
		}
	}

	private static void measure(String name, Supplier<MatchingEngine> engines, int threads) throws Exception {
		List<List<Request>> requests = requests(threads);
		long[] perSecond = new long[MEASURED_ROUNDS];
		for (int round = -WARM_UP_ROUNDS; round < MEASURED_ROUNDS; round++) {
			try (MatchingEngine engine = engines.get()) {
				long nanos = time(engine, requests);
				if (round >= 0) {
					perSecond[round] = Math.round(ORDERS * 1e9 / nanos);
				}
			}
		}
		Arrays.sort(perSecond);
		System.out.printf("| %d | %s | %,d | %,d | %,d |%n", threads, name, perSecond[MEASURED_ROUNDS / 2], perSecond[0],
				perSecond[MEASURED_ROUNDS - 1]);
	}

	private static long time(MatchingEngine engine, List<List<Request>> requests) throws InterruptedException {
		CountDownLatch ready = new CountDownLatch(requests.size());
		CountDownLatch start = new CountDownLatch(1);
		List<Thread> threads = new ArrayList<>();
		for (List<Request> mine : requests) {
			threads.add(Thread.ofPlatform().start(() -> {
				ready.countDown();
				try {
					start.await();
				}
				catch (InterruptedException e) {
					throw new IllegalStateException(e);
				}
				mine.forEach(request -> request.sendTo(engine));
			}));
		}
		ready.await();
		long begin = System.nanoTime();
		start.countDown();
		for (Thread thread : threads) {
			thread.join();
		}
		return System.nanoTime() - begin;
	}

	private static List<List<Request>> requests(int threads) {
		List<List<Request>> all = new ArrayList<>();
		int each = ORDERS / threads;
		for (int thread = 0; thread < threads; thread++) {
			Random random = new Random(SEED + thread);
			long firstId = 1 + (long) thread * each;
			List<Request> mine = new ArrayList<>(each);
			List<Request> limits = new ArrayList<>(each);
			for (long id = firstId; id < firstId + each; id++) {
				if (!limits.isEmpty() && random.nextInt(10) == 0) {
					Request target = limits.get(random.nextInt(limits.size()));
					mine.add(new Request(target.snack(), target.order(), true));
					continue;
				}
				Snack snack = Snack.values()[random.nextInt(Snack.values().length)];
				Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
				Order order = new Order(id, side, 195 + random.nextInt(11), 1 + random.nextInt(20));
				Request request = new Request(snack, order, false);
				mine.add(request);
				limits.add(request);
			}
			all.add(mine);
		}
		return all;
	}

	private record Request(Snack snack, Order order, boolean cancel) {

		void sendTo(MatchingEngine engine) {
			if (cancel) {
				engine.cancel(snack, order.id());
			}
			else {
				engine.place(snack, order);
			}
		}

	}

}
