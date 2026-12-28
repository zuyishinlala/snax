package io.github.zuyishinlala.snax.bots;

import java.util.Random;
import java.util.UUID;

import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;

class RandomOrders {

	private static final long USUAL_PRICE_IN_CENTS = 200;

	private final Random random;

	RandomOrders(Random random) {
		this.random = random;
	}

	OrderRequest limit() {
		Snack snack = Snack.values()[random.nextInt(Snack.values().length)];
		Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
		return OrderRequest.limit(snack, side, USUAL_PRICE_IN_CENTS - 10 + random.nextInt(21), 1 + random.nextInt(10));
	}

	String requestId() {
		return new UUID(random.nextLong(), random.nextLong()).toString();
	}

}
