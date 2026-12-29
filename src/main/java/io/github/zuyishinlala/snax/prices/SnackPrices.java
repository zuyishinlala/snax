package io.github.zuyishinlala.snax.prices;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import io.github.zuyishinlala.snax.engine.Snack;

/** Prices from the outside price service. When it's slow or down, this answers with the last ones it knew. */
@Component
public class SnackPrices {

	private static final long USUAL_PRICE_IN_CENTS = 200;

	private static final Duration TIMEOUT = Duration.ofMillis(500);

	private final CircuitBreaker breaker;

	private final RestClient http;

	private volatile Map<Snack, Long> lastKnown = Arrays.stream(Snack.values())
		.collect(Collectors.toMap(Function.identity(), snack -> USUAL_PRICE_IN_CENTS));

	SnackPrices(@Value("${snax.prices.url}") String url, CircuitBreaker breaker) {
		this.breaker = breaker;
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
		requests.setReadTimeout(TIMEOUT);
		this.http = RestClient.builder().baseUrl(url).requestFactory(requests).build();
	}

	public Prices latest() {
		try {
			lastKnown = breaker.call(this::fetch);
			return new Prices(lastKnown, true, breaker.state());
		}
		catch (CircuitOpenException | RestClientException | BadPricesException e) {
			return new Prices(lastKnown, false, breaker.state());
		}
	}

	private Map<Snack, Long> fetch() {
		Map<Snack, Long> prices = http.get().uri("/prices").retrieve().body(new ParameterizedTypeReference<>() {
		});
		for (Snack snack : Snack.values()) {
			if (prices == null || prices.get(snack) == null || prices.get(snack) <= 0) {
				throw new BadPricesException(snack);
			}
		}
		return Map.copyOf(prices);
	}

	/** {@code live} is false when these are the last known prices, not fresh ones. */
	public record Prices(Map<Snack, Long> pricesInCents, boolean live, CircuitBreaker.State breaker) {
	}

	private static class BadPricesException extends RuntimeException {

		BadPricesException(Snack snack) {
			super("The price service sent no usable price for " + snack);
		}

	}

}
