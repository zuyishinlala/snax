package io.github.zuyishinlala.snax.foodfight;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.stereotype.Component;

import io.github.zuyishinlala.snax.prices.SnackPriceServer;

/**
 * The gentle version behind the button on the page. For a while the price service misbehaves, nobody reads Kafka, and
 * Midnight Snacker floods the exchange. The version that kills things is scripts/food-fight.sh.
 */
@Component
public class FoodFight {

	private final ObjectProvider<SnackPriceServer> priceServer;

	private final KafkaListenerEndpointRegistry listeners;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final Duration length;

	private final AtomicReference<Instant> endsAt = new AtomicReference<>();

	FoodFight(ObjectProvider<SnackPriceServer> priceServer, KafkaListenerEndpointRegistry listeners,
			ApplicationEventPublisher events, Clock clock, @Value("${snax.food-fight.length}") Duration length) {
		this.priceServer = priceServer;
		this.listeners = listeners;
		this.events = events;
		this.clock = clock;
		this.length = length;
	}

	/** Returns false if one is already going on. */
	boolean start() {
		if (!endsAt.compareAndSet(null, clock.instant().plus(length))) {
			return false;
		}
		Thread.ofVirtual().name("food-fight").start(this::fight);
		return true;
	}

	public Status status() {
		Instant end = endsAt.get();
		if (end == null) {
			return new Status(false, 0);
		}
		return new Status(true, Math.max(0, Duration.between(clock.instant(), end).toSeconds()));
	}

	boolean listenersStopped() {
		return listeners.getListenerContainers().stream().noneMatch(MessageListenerContainer::isRunning);
	}

	private void fight() {
		try {
			priceServer.ifAvailable(server -> server.misbehave(3_000, 50));
			listeners.getListenerContainers().forEach(MessageListenerContainer::stop);
			events.publishEvent(new FoodFightStarted());
			Thread.sleep(length);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		finally {
			priceServer.ifAvailable(server -> server.misbehave(0, 0));
			listeners.getListenerContainers().forEach(MessageListenerContainer::start);
			endsAt.set(null);
		}
	}

	public record Status(boolean running, long secondsLeft) {
	}

}
