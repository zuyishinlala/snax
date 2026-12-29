package io.github.zuyishinlala.snax.exchange;

import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record OrderRequest(
		@NotNull Snack snack,
		@NotNull Side side,
		@NotNull OrderType type,
		@Positive @Max(10_000_000) Long limitPriceInCents,
		@NotNull @Positive @Max(1_000_000) Long quantity) {

	public static OrderRequest limit(Snack snack, Side side, long priceInCents, long quantity) {
		return new OrderRequest(snack, side, OrderType.LIMIT, priceInCents, quantity);
	}

	public static OrderRequest market(Snack snack, Side side, long quantity) {
		return new OrderRequest(snack, side, OrderType.MARKET, null, quantity);
	}

}
