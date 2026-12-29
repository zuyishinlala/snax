package io.github.zuyishinlala.snax.tax;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import io.github.zuyishinlala.snax.messages.Topics;
import io.github.zuyishinlala.snax.messages.TradeMessages;

@Component
class SettledTradeListener {

	private final TaxLots lots;

	private final TradeMessages messages;

	SettledTradeListener(TaxLots lots, TradeMessages messages) {
		this.lots = lots;
		this.messages = messages;
	}

	@KafkaListener(id = "tax-lots", topics = Topics.SETTLED_TRADES)
	void onSettledTrade(String message) {
		lots.record(messages.read(message));
	}

}
