package io.github.zuyishinlala.snax.bots;

import java.util.Map;
import java.util.Random;
import java.util.UUID;

import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;

class RandomOrders {

	private final Random random;

	RandomOrders(Random random) {
		this.random = random;
	}

	OrderRequest limit(Map<Snack, Long> prices) {
		Snack snack = Snack.values()[random.nextInt(Snack.values().length)];
		Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
		return OrderRequest.limit(snack, side, prices.get(snack) - 10 + random.nextInt(21), 1 + random.nextInt(10));
	}

	String requestId() {
		return new UUID(random.nextLong(), random.nextLong()).toString();
	}

}
