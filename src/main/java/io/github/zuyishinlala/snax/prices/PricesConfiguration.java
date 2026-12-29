package io.github.zuyishinlala.snax.prices;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Random;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class PricesConfiguration {

	private static final int FAILURES_TO_OPEN = 5;

	private static final Duration OPEN_FOR = Duration.ofSeconds(10);

	@Bean
	CircuitBreaker priceBreaker() {
		return new CircuitBreaker("snack prices", FAILURES_TO_OPEN, OPEN_FOR, Clock.systemUTC());
	}

	/** Saves starting a second program just to try the app. */
	@Bean
	@ConditionalOnProperty("snax.prices.built-in")
	SnackPriceServer snackPriceServer(@Value("${snax.prices.url}") URI url) throws IOException {
		return new SnackPriceServer(url.getPort(), new Random());
	}

}
