package io.github.zuyishinlala.snax.messages;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TradeMessages {

	private final JsonMapper json = JsonMapper.builder()
		.enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	String write(TradeMessage message) {
		return json.writeValueAsString(message);
	}

	public TradeMessage read(String text) {
		try {
			TradeMessage message = json.readValue(text, TradeMessage.class);
			if (message == null || message.snack() == null || message.tradeDay() == null) {
				throw new BrokenMessageException("Trade message with missing fields: " + text, null);
			}
			return message;
		}
		catch (JacksonException e) {
			throw new BrokenMessageException("Not a trade message: " + text, e);
		}
	}

}
