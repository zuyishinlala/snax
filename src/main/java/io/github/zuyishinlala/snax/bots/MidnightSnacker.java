package io.github.zuyishinlala.snax.bots;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.zuyishinlala.snax.bots.ExchangeClient.Reply;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;

/** Does nothing for a while, then floods the exchange. */
public class MidnightSnacker implements Bot {

	static final int ORDERS_IN_A_FLOOD = 500;

	private static final int AT_ONCE = 20;

	private static final int QUIET_TURNS = 50;

	private final RandomOrders orders;

	private int turns;

	public MidnightSnacker(Random random) {
		this.orders = new RandomOrders(random);
	}

	@Override
	public String name() {
		return "midnight-snacker";
	}

	@Override
	public void act(ExchangeClient exchange) {
		turns++;
		if (turns % QUIET_TURNS == 0) {
			flood(exchange);
		}
	}

	void flood(ExchangeClient exchange) {
		Map<Snack, Long> prices = exchange.prices();
		List<Callable<Reply>> requests = new ArrayList<>();
		for (int i = 0; i < ORDERS_IN_A_FLOOD; i++) {
			String requestId = orders.requestId();
			OrderRequest order = orders.limit(prices);
			requests.add(() -> exchange.place(name(), requestId, order));
		}
		try (ExecutorService threads = Executors.newFixedThreadPool(AT_ONCE, Thread.ofVirtual().factory())) {
			for (Future<Reply> request : threads.invokeAll(requests)) {
				request.resultNow();
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

}
