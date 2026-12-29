package io.github.zuyishinlala.snax.messages;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Messages waiting to go to Kafka. A message is saved in the same transaction as the change it describes, so either both
 * exist or neither does.
 */
@Component
public class Outbox {

	private final JdbcClient jdbc;

	private final TradeMessages messages;

	Outbox(JdbcClient jdbc, TradeMessages messages) {
		this.jdbc = jdbc;
		this.messages = messages;
	}

	/** Messages about one snack share a key, so Kafka keeps them in order. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void add(String topic, TradeMessage message) {
		jdbc.sql("insert into outbox (topic, message_key, payload) values (:topic, :key, :payload)")
			.param("topic", topic)
			.param("key", message.snack())
			.param("payload", messages.write(message))
			.update();
	}

}
