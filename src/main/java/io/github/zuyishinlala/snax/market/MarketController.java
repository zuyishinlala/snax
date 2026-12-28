package io.github.zuyishinlala.snax.market;

import java.time.LocalDate;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MarketController {

	private final MarketClock clock;

	MarketController(MarketClock clock) {
		this.clock = clock;
	}

	@GetMapping("/api/market")
	Market market() {
		return new Market(clock.today());
	}

	record Market(LocalDate today) {
	}

}
