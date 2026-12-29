package io.github.zuyishinlala.snax.messages;

import java.time.LocalDate;

public record TradeMessage(long tradeId, String snack, long buyerId, long sellerId, long priceInCents, long quantity,
		LocalDate tradeDay) {
}
