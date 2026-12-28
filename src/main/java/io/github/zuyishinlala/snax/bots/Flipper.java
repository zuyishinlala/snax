package io.github.zuyishinlala.snax.bots;

import java.time.LocalDate;
import java.util.List;
import java.util.Random;

import io.github.zuyishinlala.snax.bots.ExchangeClient.OpenLot;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;

/** Buys, then sells everything two days later, so all its gains are short-term. */
public class Flipper implements Bot {

	/** Acting sooner could sell the same shares twice, because yesterday's sale may not have settled yet. */
	private static final int DAYS_UNTIL_SETTLED = 2;

	private final Random random;

	private final RandomOrders orders;

	private LocalDate lastDay;

	public Flipper(Random random) {
		this.random = random;
		this.orders = new RandomOrders(random);
	}

	@Override
	public String name() {
		return "flipper";
	}

	@Override
	public void act(ExchangeClient exchange) {
		LocalDate today = exchange.today();
		if (lastDay != null && today.isBefore(lastDay.plusDays(DAYS_UNTIL_SETTLED))) {
			return;
		}
		List<OpenLot> lots = exchange.lots(name());
		if (lots.isEmpty()) {
			Snack snack = Snack.values()[random.nextInt(Snack.values().length)];
			exchange.place(name(), orders.requestId(), OrderRequest.market(snack, Side.BUY, 1 + random.nextInt(10)));
		}
		for (OpenLot lot : lots) {
			exchange.place(name(), orders.requestId(), OrderRequest.market(lot.snack(), Side.SELL, lot.quantity()));
		}
		lastDay = today;
	}

}
