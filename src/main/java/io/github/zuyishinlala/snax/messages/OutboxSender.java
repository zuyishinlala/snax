package io.github.zuyishinlala.snax.messages;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends waiting messages in order, then marks them as sent. If the app dies between the two, the same messages go out
 * again, so every listener has to cope with repeats.
 */
@Component
class OutboxSender {

	private static final Logger log = LoggerFactory.getLogger(OutboxSender.class);

	private static final int BATCH = 200;

	private static final int LOCK = 5_730;

	private final JdbcClient jdbc;

	private final TransactionTemplate transaction;

	private final KafkaTemplate<String, String> kafka;

	OutboxSender(JdbcClient jdbc, TransactionTemplate transaction, KafkaTemplate<String, String> kafka) {
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.kafka = kafka;
	}

	@Scheduled(fixedDelayString = "${snax.outbox.pause}")
	void sendWaiting() {
		try {
			while (transaction.execute(status -> sendBatch()) == BATCH) {
				log.debug("Sent a full batch, checking for more");
			}
		}
		catch (RuntimeException e) {
			log.warn("Messages stay in the outbox for now: {}", e.getMessage());
		}
	}

	private int sendBatch() {
		boolean onlySender = jdbc.sql("select pg_try_advisory_xact_lock(:lock)")
			.param("lock", LOCK)
			.query(Boolean.class)
			.single();
		if (!onlySender) {
			return 0;
		}
		List<Waiting> batch = jdbc.sql("""
				select id, topic, message_key, payload from outbox
				where sent_at is null order by id limit :limit
				""").param("limit", BATCH).query(Waiting.class).list();
		if (batch.isEmpty()) {
			return 0;
		}
		List<CompletableFuture<?>> sending = new ArrayList<>();
		for (Waiting message : batch) {
			sending.add(kafka.send(message.topic(), message.messageKey(), message.payload()));
		}
		CompletableFuture.allOf(sending.toArray(CompletableFuture[]::new)).orTimeout(15, TimeUnit.SECONDS).join();
		jdbc.sql("update outbox set sent_at = now() where id in (:ids)")
			.param("ids", batch.stream().map(Waiting::id).toList())
			.update();
		return batch.size();
	}

	private record Waiting(long id, String topic, String messageKey, String payload) {
	}

}
