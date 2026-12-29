package io.github.zuyishinlala.snax.exchange;

import java.util.List;

import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;

public record OrderView(long id, String trader, Snack snack, Side side, OrderType type, Long limitPriceInCents,
		long quantity, long remaining, OrderStatus status, List<Fill> fills) {

	/** A filled order can still lose a trade: if someone can't pay or deliver, that trade is cancelled later. */
	public record Fill(long tradeId, long priceInCents, long quantity, SettlementStatus settlement) {
	}

	public enum SettlementStatus {
		PENDING, SETTLED, CANCELLED
	}

}
