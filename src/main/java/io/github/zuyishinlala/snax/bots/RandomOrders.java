package io.github.zuyishinlala.snax.bots;

import java.util.Random;
import java.util.UUID;

import io.github.zuyishinlala.snax.bots.ExchangeClient.News;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.prices.Headline;

class RandomOrders {

	private final Random random;

	RandomOrders(Random random) {
		this.random = random;
	}

	/** One order in three follows the news. */
	OrderRequest limit(News news) {
		Snack snack = Snack.values()[random.nextInt(Snack.values().length)];
		Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
		Headline headline = news.headline();
		if (headline != null && random.nextInt(3) == 0) {
			snack = headline.snack();
			side = headline.wanted() ? Side.BUY : Side.SELL;
		}
		return OrderRequest.limit(snack, side, news.pricesInCents().get(snack) - 10 + random.nextInt(21), 1 + random.nextInt(10));
	}

	String requestId() {
		return new UUID(random.nextLong(), random.nextLong()).toString();
	}

}
