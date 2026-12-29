package io.github.zuyishinlala.snax.settlement;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.github.zuyishinlala.snax.market.MarketClock;

@Component
@ConditionalOnProperty("snax.market.running")
class MarketDays {

	private final MarketClock clock;

	private final Settlement settlement;

	private boolean caughtUp;

	MarketDays(MarketClock clock, Settlement settlement) {
		this.clock = clock;
		this.settlement = settlement;
	}

	/**
	 * The first run only finishes what the last app started, so a restart never skips a day. It runs here rather than during
	 * startup, because the app doesn't report itself ready until its startup work is done.
	 */
	@Scheduled(fixedDelayString = "${snax.market.day-length}")
	void nextDay() {
		if (caughtUp) {
			clock.startNextDay();
		}
		caughtUp = true;
		settlement.settleDue();
	}

}
