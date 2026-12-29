package io.github.zuyishinlala.snax.bots;

import java.util.Random;

/** Cancels nine out of ten of its orders. */
public class PickyEater implements Bot {

	private final Random random;

	private final RandomOrders orders;

	public PickyEater(Random random) {
		this.random = random;
		this.orders = new RandomOrders(random);
	}

	@Override
	public String name() {
		return "picky-eater";
	}

	@Override
	public void act(ExchangeClient exchange) {
		ExchangeClient.Reply reply = exchange.place(name(), orders.requestId(), orders.limit(exchange.prices()));
		if (random.nextInt(10) < 9) {
			reply.order().ifPresent(order -> exchange.cancel(name(), order.id()));
		}
	}

}
