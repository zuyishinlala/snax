package io.github.zuyishinlala.snax.messages;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.bots.DoubleDipper;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.market.MarketClock;
import io.github.zuyishinlala.snax.settlement.Settlement;

class MessagesTest extends IntegrationTest {

	private static final Map<String, String> TOPIC_BY_LISTENER = Map.of("settlement", Topics.TRADES, "tax-lots",
			Topics.SETTLED_TRADES);

	@Autowired
	KafkaContainer kafka;

	@Autowired
	KafkaTemplate<String, String> template;

	@Autowired
	KafkaListenerEndpointRegistry listeners;

	@Autowired
	Settlement settlement;

	@Autowired
	MarketClock clock;

	@Test
	void replayingEveryMessageChangesNothing() throws Exception {
		long seed = Long.getLong("snax.seed", System.nanoTime());
		System.out.println("MessagesTest seed: " + seed);
		try (Admin admin = Admin.create(Map.of("bootstrap.servers", kafka.getBootstrapServers()))) {
			Map<String, Map<TopicPartition, Long>> starts = new HashMap<>();
			for (String listener : TOPIC_BY_LISTENER.keySet()) {
				starts.put(listener, ends(admin, listener));
			}
			DoubleDipper bot = new DoubleDipper(new Random(seed));
			for (int day = 0; day < 3; day++) {
				for (int order = 0; order < 100; order++) {
					bot.act(client);
				}
				nextDay();
			}
			List<Map<String, Object>> before = everythingSettlementAndTaxLotsWrote();
			assertThat(count("lot_sales")).as("seed %d", seed).isPositive();

			for (String listener : TOPIC_BY_LISTENER.keySet()) {
				listeners.getListenerContainer(listener).stop();
				rewind(admin, listener, starts.get(listener));
				assertThat(readSoFar(admin, listener)).isEqualTo(sum(starts.get(listener)));
				listeners.getListenerContainer(listener).start();
			}
			for (String listener : TOPIC_BY_LISTENER.keySet()) {
				long end = sum(ends(admin, listener));
				long messages = end - sum(starts.get(listener));
				assertThat(messages).isPositive();
				waitUntil(listener + " to read " + messages + " messages again", () -> readSoFar(admin, listener) == end);
				System.out.println("Replayed " + messages + " messages to " + listener);
			}

			assertThat(everythingSettlementAndTaxLotsWrote()).as("seed %d", seed).isEqualTo(before);
			assertGoldenRulesHold();
		}
	}

	@Test
	void brokenMessageGoesToTheDeadLetterTopicAndTheNextOneStillWorks() {
		String broken = "not a trade " + UUID.randomUUID();
		template.send(Topics.TRADES, "BOBA", broken).join();
		template.send(Topics.SETTLED_TRADES, "BOBA", broken).join();
		trade();

		nextDay();

		assertThat(count("settlements where status = 'SETTLED'")).isEqualTo(1);
		assertThat(count("tax_lots where trade_id is not null")).isEqualTo(1);
		assertThat(messagesIn(Topics.deadLettersOf(Topics.TRADES), broken)).isEqualTo(1);
		assertThat(messagesIn(Topics.deadLettersOf(Topics.SETTLED_TRADES), broken)).isEqualTo(1);
	}

	@Test
	void tradesWaitInTheOutboxWhileKafkaIsDown() {
		String container = kafka.getContainerId();
		kafka.getDockerClient().pauseContainerCmd(container).exec();
		try {
			trade();
			assertThat(count("trades")).isEqualTo(1);
			assertThat(count("outbox where sent_at is null")).isEqualTo(1);
			assertThat(count("settlements")).isZero();
		}
		finally {
			kafka.getDockerClient().unpauseContainerCmd(container).exec();
		}

		nextDay();

		assertThat(count("settlements where status = 'SETTLED'")).isEqualTo(1);
		assertGoldenRulesHold();
	}

	private void trade() {
		client.place("ana", "s", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));
		client.place("ben", "b", OrderRequest.limit(Snack.BOBA, Side.BUY, 205, 5));
	}

	private void nextDay() {
		waitForMessages();
		clock.startNextDay();
		settlement.settleDue();
		waitForMessages();
	}

	private List<Map<String, Object>> everythingSettlementAndTaxLotsWrote() {
		List<Map<String, Object>> rows = new ArrayList<>();
		for (String table : List.of("settlements order by trade_id", "ledger_entries order by id", "postings order by id",
				"tax_lots order by id", "lot_sales order by id")) {
			rows.addAll(jdbc.sql("select * from " + table).query().listOfRows());
		}
		return rows;
	}

	private static void rewind(Admin admin, String listener, Map<TopicPartition, Long> starts) throws Exception {
		Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();
		starts.forEach((partition, offset) -> offsets.put(partition, new OffsetAndMetadata(offset)));
		admin.alterConsumerGroupOffsets(listener, offsets).all().get();
	}

	private static long sum(Map<TopicPartition, Long> offsets) {
		return offsets.values().stream().mapToLong(Long::longValue).sum();
	}

	private static Map<TopicPartition, Long> ends(Admin admin, String listener) {
		try {
			String topic = TOPIC_BY_LISTENER.get(listener);
			Map<TopicPartition, OffsetSpec> latest = admin.describeTopics(List.of(topic))
				.allTopicNames()
				.get()
				.get(topic)
				.partitions()
				.stream()
				.collect(Collectors.toMap(info -> new TopicPartition(topic, info.partition()), info -> OffsetSpec.latest()));
			return admin.listOffsets(latest)
				.all()
				.get()
				.entrySet()
				.stream()
				.collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().offset()));
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static long readSoFar(Admin admin, String listener) {
		try {
			return admin.listConsumerGroupOffsets(listener)
				.partitionsToOffsetAndMetadata()
				.get()
				.values()
				.stream()
				.mapToLong(OffsetAndMetadata::offset)
				.sum();
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private long messagesIn(String topic, String text) {
		Map<String, Object> settings = Map.of("bootstrap.servers", kafka.getBootstrapServers(), "group.id",
				UUID.randomUUID().toString(), "auto.offset.reset", "earliest");
		try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(settings, new StringDeserializer(),
				new StringDeserializer())) {
			consumer.subscribe(List.of(topic));
			long found = 0;
			for (int poll = 0; poll < 20 && found == 0; poll++) {
				for (var message : consumer.poll(Duration.ofMillis(500))) {
					if (message.value().equals(text)) {
						found++;
					}
				}
			}
			return found;
		}
	}

}
