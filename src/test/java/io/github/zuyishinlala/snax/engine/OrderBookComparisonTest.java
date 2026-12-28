package io.github.zuyishinlala.snax.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;

import org.junit.jupiter.api.Test;

class OrderBookComparisonTest {

	@Test
	void agreesWithTheSimplestPossibleBookOnRandomOrders() {
		long seed = Long.getLong("snax.seed", System.nanoTime());
		System.out.println("OrderBookComparisonTest seed: " + seed);
		Random random = new Random(seed);
		OrderBook book = new OrderBook();
		SlowOrderBook slow = new SlowOrderBook();

		for (long id = 1; id <= 20_000; id++) {
			Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
			long quantity = 1 + random.nextInt(20);
			int action = random.nextInt(10);
			if (action < 6) {
				Order order = new Order(id, side, 190 + random.nextInt(21), quantity);
				assertThat(book.place(order)).as("seed %d, %s", seed, order).isEqualTo(slow.place(order));
			}
			else if (action < 7) {
				MarketOrder order = new MarketOrder(id, side, quantity);
				assertThat(book.place(order)).as("seed %d, %s", seed, order).isEqualTo(slow.place(order));
			}
			else {
				long target = 1 + random.nextLong(id);
				assertThat(book.cancel(target)).as("seed %d, cancel %d", seed, target).isEqualTo(slow.cancel(target));
			}
		}
	}

}
