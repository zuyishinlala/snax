package io.github.zuyishinlala.snax.engine;

public record Trade(long buyOrderId, long sellOrderId, long priceInCents, long quantity) {
}
