package io.github.zuyishinlala.snax.settlement;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import io.github.zuyishinlala.snax.market.MarketClock;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty("snax.market.running")
class MarketDays {

	private final MarketClock clock;

	private final Settlement settlement;

	MarketDays(MarketClock clock, Settlement settlement) {
		this.clock = clock;
		this.settlement = settlement;
	}

	@EventListener(ApplicationReadyEvent.class)
	void finishWhatTheLastRunStarted() {
		settlement.settleDue();
	}

	@Scheduled(initialDelayString = "${snax.market.day-length}", fixedDelayString = "${snax.market.day-length}")
	void nextDay() {
		clock.startNextDay();
		settlement.settleDue();
	}

}
