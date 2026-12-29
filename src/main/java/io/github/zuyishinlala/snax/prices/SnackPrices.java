package io.github.zuyishinlala.snax.prices;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.prices.SnackPriceServer.PriceList;

/** Prices from the outside price service. When it's slow or down, this answers with the last ones it knew. */
@Component
public class SnackPrices {

	private static final long USUAL_PRICE_IN_CENTS = 200;

	private static final Duration TIMEOUT = Duration.ofMillis(500);

	private final CircuitBreaker breaker;

	private final RestClient http;

	private volatile PriceList lastKnown = new PriceList(Arrays.stream(Snack.values())
		.collect(Collectors.toMap(Function.identity(), snack -> USUAL_PRICE_IN_CENTS)), null);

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
			return latest(true);
		}
		catch (CircuitOpenException | RestClientException | BadPricesException e) {
			return latest(false);
		}
	}

	private Prices latest(boolean live) {
		PriceList list = lastKnown;
		return new Prices(list.prices(), list.headline(), live, breaker.state());
	}

	private PriceList fetch() {
		PriceList list = http.get().uri("/prices").retrieve().body(PriceList.class);
		for (Snack snack : Snack.values()) {
			if (list == null || list.prices() == null || list.prices().getOrDefault(snack, 0L) <= 0) {
				throw new BadPricesException(snack);
			}
		}
		return new PriceList(Map.copyOf(list.prices()), list.headline());
	}

	/** {@code live} is false when these are the last known prices, not fresh ones. The headline is null until the first news. */
	public record Prices(Map<Snack, Long> pricesInCents, Headline headline, boolean live, CircuitBreaker.State breaker) {
	}

	private static class BadPricesException extends RuntimeException {

		BadPricesException(Snack snack) {
			super("The price service sent no usable price for " + snack);
		}

	}

}
