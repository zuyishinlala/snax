package io.github.zuyishinlala.snax.messages;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin.NewTopics;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
class KafkaConfiguration {

	private static final int PARTITIONS = 3;

	private static final long RETRY_EVERY_MILLIS = 1_000;

	@Bean
	NewTopics topics() {
		return new NewTopics(
				TopicBuilder.name(Topics.TRADES).partitions(PARTITIONS).build(),
				TopicBuilder.name(Topics.SETTLED_TRADES).partitions(PARTITIONS).build(),
				TopicBuilder.name(Topics.deadLettersOf(Topics.TRADES)).partitions(PARTITIONS).build(),
				TopicBuilder.name(Topics.deadLettersOf(Topics.SETTLED_TRADES)).partitions(PARTITIONS).build());
	}

	/**
	 * A message that can never work goes to the dead-letter topic straight away. Anything else, such as the database being
	 * down, is retried until it works, because giving up would lose a trade.
	 */
	@Bean
	DefaultErrorHandler messageErrorHandler(KafkaTemplate<String, String> kafka) {
		DefaultErrorHandler handler = new DefaultErrorHandler(new DeadLetterPublishingRecoverer(kafka),
				new FixedBackOff(RETRY_EVERY_MILLIS, FixedBackOff.UNLIMITED_ATTEMPTS));
		// Carry on with the messages already fetched. By default, each bad message makes the listener fetch the rest again.
		handler.setSeekAfterError(false);
		handler.addNotRetryableExceptions(BrokenMessageException.class, DataIntegrityViolationException.class,
				IllegalArgumentException.class);
		return handler;
	}

}
