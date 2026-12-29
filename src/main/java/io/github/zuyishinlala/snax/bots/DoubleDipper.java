package io.github.zuyishinlala.snax.bots;

import java.util.Random;

import io.github.zuyishinlala.snax.exchange.OrderRequest;

/** Sends every order twice. */
public class DoubleDipper implements Bot {

	private final RandomOrders orders;

	public DoubleDipper(Random random) {
		this.orders = new RandomOrders(random);
	}

	@Override
	public String name() {
		return "double-dipper";
	}

	@Override
	public void act(ExchangeClient exchange) {
		String requestId = orders.requestId();
		OrderRequest order = orders.limit(exchange.prices());
		exchange.place(name(), requestId, order);
		exchange.place(name(), requestId, order);
	}

}
