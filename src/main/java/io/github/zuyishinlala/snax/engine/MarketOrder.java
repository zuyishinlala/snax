package io.github.zuyishinlala.snax.engine;

import java.util.Objects;

public record MarketOrder(long id, Side side, long quantity) {

	public MarketOrder {
		Objects.requireNonNull(side, "side");
		if (quantity <= 0) {
			throw new IllegalArgumentException("Quantity must be positive: " + quantity);
		}
	}

}
