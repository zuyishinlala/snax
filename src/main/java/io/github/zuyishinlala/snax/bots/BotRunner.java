package io.github.zuyishinlala.snax.bots;

import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import io.github.zuyishinlala.snax.foodfight.FoodFightStarted;
import jakarta.annotation.PreDestroy;

@Component
@ConditionalOnProperty("snax.bots.enabled")
class BotRunner {

	private static final Logger log = LoggerFactory.getLogger(BotRunner.class);

	private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

	private final ExchangeClient exchange;

	private final Duration pause;

	BotRunner(@Value("${snax.bots.url}") String url, @Value("${snax.bots.password}") String password,
			@Value("${snax.bots.pause}") Duration pause) {
		this.exchange = ExchangeClient.thatKeepsTrying(url, password);
		this.pause = pause;
	}

	@EventListener(ApplicationReadyEvent.class)
	void start() {
		List.of(new DoubleDipper(new Random()), new PickyEater(new Random()), new Butterfingers(new Random()),
				new Flipper(new Random()), new Hoarder(new Random()), new MidnightSnacker(new Random()))
			.forEach(bot -> threads.submit(() -> keepActing(bot)));
	}

	@EventListener(FoodFightStarted.class)
	void joinTheFoodFight() {
		threads.submit(() -> new MidnightSnacker(new Random()).flood(exchange));
	}

	@PreDestroy
	void stop() {
		threads.shutdownNow();
	}

	private void keepActing(Bot bot) {
		while (!Thread.currentThread().isInterrupted()) {
			try {
				bot.act(exchange);
				Thread.sleep(pause);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			catch (RuntimeException e) {
				log.warn("{} couldn't reach the exchange: {}", bot.name(), e.getMessage());
				pauseAfterFailure();
			}
		}
	}

	private void pauseAfterFailure() {
		try {
			Thread.sleep(Duration.ofSeconds(1));
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

}
