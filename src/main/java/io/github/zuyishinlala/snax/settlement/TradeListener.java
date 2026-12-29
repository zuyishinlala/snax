package io.github.zuyishinlala.snax.settlement;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import io.github.zuyishinlala.snax.messages.Topics;
import io.github.zuyishinlala.snax.messages.TradeMessages;

@Component
class TradeListener {

	private final Settlement settlement;

	private final TradeMessages messages;

	TradeListener(Settlement settlement, TradeMessages messages) {
		this.settlement = settlement;
		this.messages = messages;
	}

	@KafkaListener(id = "settlement", topics = Topics.TRADES)
	void onTrade(String message) {
		settlement.schedule(messages.read(message));
	}

}
