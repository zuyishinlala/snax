package io.github.zuyishinlala.snax.bots;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;

import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.exchange.OrderView;

public class ExchangeClient {

	private static final Logger log = LoggerFactory.getLogger(ExchangeClient.class);

	private static final int MANY_ATTEMPTS = 40;

	private static final long FIRST_PAUSE_MILLIS = 100;

	private static final long LONGEST_PAUSE_MILLIS = 2_000;

	private final RestClient http;

	private final int attempts;

	/** Tries everything once. */
	public ExchangeClient(String baseUrl) {
		this(RestClient.create(baseUrl), 1);
	}

	ExchangeClient(RestClient http, int attempts) {
		this.http = http;
		this.attempts = attempts;
	}

	/** Resends an order or a cancel that got no answer, for about a minute. The exchange may be restarting. */
	static ExchangeClient thatKeepsTrying(String baseUrl) {
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
		requests.setReadTimeout(Duration.ofSeconds(5));
		return new ExchangeClient(RestClient.builder().baseUrl(baseUrl).requestFactory(requests).build(), MANY_ATTEMPTS);
	}

	public Reply place(String trader, String requestId, OrderRequest request) {
		return send(trader, requestId, request);
	}

	public Reply placeRaw(String trader, String requestId, String json) {
		return send(trader, requestId, json);
	}

	public Reply cancel(String trader, long orderId) {
		return keepTrying(() -> http.delete()
			.uri("/api/traders/{trader}/orders/{id}", trader, orderId)
			.exchange((request, response) -> reply(response)));
	}

	public LocalDate today() {
		return http.get().uri("/api/market").retrieve().body(Market.class).today();
	}

	public List<OpenLot> lots(String trader) {
		return List.of(http.get().uri("/api/traders/{trader}/lots", trader).retrieve().body(OpenLot[].class));
	}

	public Map<Snack, Long> prices() {
		return http.get().uri("/api/prices").retrieve().body(Prices.class).pricesInCents();
	}

	private Reply send(String trader, String requestId, Object body) {
		Reply reply = keepTrying(() -> http.post()
			.uri("/api/traders/{trader}/orders", trader)
			.header("Idempotency-Key", requestId)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange((request, response) -> reply(response)));
		reply.order().ifPresent(order -> log.debug("Confirmed order {}", order.id()));
		return reply;
	}

	/** Without an answer, nobody knows if the order went through. Resending is safe because the request ID stays the same. */
	private Reply keepTrying(Supplier<Reply> request) {
		for (int attempt = 1; true; attempt++) {
			try {
				Reply reply = request.get();
				if (reply.status() < 500 || attempt == attempts) {
					return reply;
				}
			}
			catch (ResourceAccessException e) {
				if (attempt == attempts) {
					throw e;
				}
			}
			pauseAfter(attempt);
			log.debug("Resending, attempt {}", attempt + 1);
		}
	}

	/** Waits longer each time, and a random part of that, so the bots don't all come back at the same moment. */
	private static void pauseAfter(int attempt) {
		long longest = Math.min(LONGEST_PAUSE_MILLIS, FIRST_PAUSE_MILLIS << Math.min(attempt - 1, 10));
		try {
			Thread.sleep(ThreadLocalRandom.current().nextLong(longest / 2, longest + 1));
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CancellationException("Stopped while waiting to resend");
		}
	}

	private static Reply reply(ConvertibleClientHttpResponse response) throws IOException {
		int status = response.getStatusCode().value();
		return new Reply(status, status < 300 ? Optional.ofNullable(response.bodyTo(OrderView.class)) : Optional.empty());
	}

	private record Market(LocalDate today) {
	}

	private record Prices(Map<Snack, Long> pricesInCents) {
	}

	public record OpenLot(Snack snack, LocalDate acquiredOn, long costInCents, long quantity) {
	}

	public record Reply(int status, Optional<OrderView> order) {
	}

}
