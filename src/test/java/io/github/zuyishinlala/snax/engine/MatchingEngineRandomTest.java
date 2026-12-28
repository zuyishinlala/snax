package io.github.zuyishinlala.snax.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The seed fixes which orders each thread sends, not how the threads interleave. Replay with
 * {@code -Dsnax.seed=<seed>}, and use {@link OrderBookComparisonTest} for failures that don't need threads.
 */
class MatchingEngineRandomTest {

	private static final int THREADS = 8;

	private static final int ORDERS_PER_THREAD = 1_250;

	static Stream<MatchingEngine> engines() {
		return Stream.of(new LockMatchingEngine(), new WorkerMatchingEngine());
	}

	@ParameterizedTest
	@MethodSource("engines")
	void tenThousandOrdersFromManyThreadsKeepTheGoldenRules(MatchingEngine engine) throws Exception {
		long seed = Long.getLong("snax.seed", System.nanoTime());
		System.out.println(engine.getClass().getSimpleName() + " seed: " + seed);
		Map<Long, Placed> placed = new ConcurrentHashMap<>();
		Map<Snack, Queue<Trade>> trades = new ConcurrentHashMap<>();
		Set<Long> cancelled = ConcurrentHashMap.newKeySet();
		for (Snack snack : Snack.values()) {
			trades.put(snack, new ConcurrentLinkedQueue<>());
		}

		try (engine; ExecutorService threads = Executors.newFixedThreadPool(THREADS)) {
			CountDownLatch start = new CountDownLatch(1);
			List<Future<?>> running = new ArrayList<>();
			for (int thread = 0; thread < THREADS; thread++) {
				Random random = new Random(seed + thread);
				long firstId = 1 + (long) thread * ORDERS_PER_THREAD;
				running.add(threads.submit(() -> {
					start.await();
					sendOrders(engine, random, firstId, placed, trades, cancelled);
					return null;
				}));
			}
			start.countDown();
			for (Future<?> thread : running) {
				thread.get();
			}

			assertThat(placed).hasSize(THREADS * ORDERS_PER_THREAD);
			checkGoldenRules(engine, "seed " + seed, placed, trades, cancelled);
		}
	}

	private static void sendOrders(MatchingEngine engine, Random random, long firstId, Map<Long, Placed> placed,
			Map<Snack, Queue<Trade>> trades, Set<Long> cancelled) {
		for (long id = firstId; id < firstId + ORDERS_PER_THREAD; id++) {
			Snack snack = Snack.values()[random.nextInt(2)];
			Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
			long quantity = 1 + random.nextInt(20);
			long price = 195 + random.nextInt(11);
			boolean market = random.nextInt(10) == 0;
			placed.put(id, new Placed(snack, side, market, price, quantity));
			trades.get(snack).addAll(market
					? engine.place(snack, new MarketOrder(id, side, quantity))
					: engine.place(snack, new Order(id, side, price, quantity)));

			if (random.nextInt(4) == 0) {
				long target = firstId + random.nextLong(id - firstId + 1);
				if (engine.cancel(placed.get(target).snack(), target)) {
					cancelled.add(target);
				}
			}
		}
	}

	private static void checkGoldenRules(MatchingEngine engine, String seed, Map<Long, Placed> placed,
			Map<Snack, Queue<Trade>> trades, Set<Long> cancelled) {
		Map<Long, Long> filled = new HashMap<>();
		trades.forEach((snack, snackTrades) -> {
			assertThat(snackTrades.isEmpty()).as(seed).isEqualTo(snack.ordinal() > 1);
			for (Trade trade : snackTrades) {
				Placed buy = placed.get(trade.buyOrderId());
				Placed sell = placed.get(trade.sellOrderId());
				assertThat(buy.side()).as(seed).isEqualTo(Side.BUY);
				assertThat(sell.side()).as(seed).isEqualTo(Side.SELL);
				assertThat(buy.snack()).as(seed).isEqualTo(snack);
				assertThat(sell.snack()).as(seed).isEqualTo(snack);
				assertThat(buy.market() || trade.priceInCents() <= buy.price()).as("%s, %s", seed, trade).isTrue();
				assertThat(sell.market() || trade.priceInCents() >= sell.price()).as("%s, %s", seed, trade).isTrue();
				filled.merge(trade.buyOrderId(), trade.quantity(), Long::sum);
				filled.merge(trade.sellOrderId(), trade.quantity(), Long::sum);
			}
		});

		placed.forEach((id, order) -> {
			long unfilled = order.quantity() - filled.getOrDefault(id, 0L);
			long waiting = engine.withBook(order.snack(), book -> book.remainingQuantity(id));
			assertThat(unfilled).as("%s, order %d", seed, id).isNotNegative();
			assertThat(waiting).as("%s, order %d", seed, id)
				.isEqualTo(order.market() || cancelled.contains(id) ? 0 : unfilled);
		});

		for (Snack snack : trades.keySet()) {
			engine.withBook(snack, book -> {
				if (book.bestPrice(Side.BUY).isPresent() && book.bestPrice(Side.SELL).isPresent()) {
					assertThat(book.bestPrice(Side.BUY).getAsLong()).as(seed)
						.isLessThan(book.bestPrice(Side.SELL).getAsLong());
				}
				return null;
			});
		}
	}

	private record Placed(Snack snack, Side side, boolean market, long price, long quantity) {
	}

}
