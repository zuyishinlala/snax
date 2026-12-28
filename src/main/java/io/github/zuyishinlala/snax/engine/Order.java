package io.github.zuyishinlala.snax.engine;

import java.util.Objects;

public record Order(long id, Side side, long priceInCents, long quantity) {

	public Order {
		Objects.requireNonNull(side, "side");
		if (priceInCents <= 0) {
			throw new IllegalArgumentException("Price must be positive: " + priceInCents);
		}
		if (quantity <= 0) {
			throw new IllegalArgumentException("Quantity must be positive: " + quantity);
		}
	}

}
