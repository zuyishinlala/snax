package io.github.zuyishinlala.snax.prices;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.zuyishinlala.snax.prices.SnackPrices.Prices;

@RestController
class PriceController {

	private final SnackPrices prices;

	PriceController(SnackPrices prices) {
		this.prices = prices;
	}

	@GetMapping("/api/prices")
	Prices prices() {
		return prices.latest();
	}

}
