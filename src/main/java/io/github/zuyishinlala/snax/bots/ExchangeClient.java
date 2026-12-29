package io.github.zuyishinlala.snax.bots;

import java.io.IOException;
import java.net.CookieManager;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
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
import io.github.zuyishinlala.snax.prices.Headline;

public class ExchangeClient {

	private static final Logger log = LoggerFactory.getLogger(ExchangeClient.class);

	private static final int MANY_ATTEMPTS = 40;

	private static final long FIRST_PAUSE_MILLIS = 100;

	private static final long LONGEST_PAUSE_MILLIS = 2_000;

	private final String baseUrl;

	private final String password;

	private final Duration timeout;

	private final int attempts;

	private final RestClient anyone;

	private final Map<String, RestClient> signedIn = new ConcurrentHashMap<>();

	/** Tries everything once. Every trader uses the same password. */
	public ExchangeClient(String baseUrl, String password) {
		this(baseUrl, password, Duration.ofSeconds(30), 1);
	}

	private ExchangeClient(String baseUrl, String password, Duration timeout, int attempts) {
		this.baseUrl = baseUrl;
		this.password = password;
		this.timeout = timeout;
		this.attempts = attempts;
		this.anyone = newClient().build();
	}

	/** Resends an order or a cancel that got no answer, for about a minute. The exchange may be restarting. */
	static ExchangeClient thatKeepsTrying(String baseUrl, String password) {
		return new ExchangeClient(baseUrl, password, Duration.ofSeconds(5), MANY_ATTEMPTS);
	}

	/** Each trader keeps their own cookies, so the exchange remembers them after the first request. */
	private RestClient as(String trader) {
		return signedIn.computeIfAbsent(trader,
				name -> newClient().defaultHeaders(headers -> headers.setBasicAuth(name, password)).build());
	}

	private RestClient.Builder newClient() {
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().cookieHandler(new CookieManager()).connectTimeout(Duration.ofSeconds(1)).build());
		requests.setReadTimeout(timeout);
		return RestClient.builder().baseUrl(baseUrl).requestFactory(requests);
	}

	public Reply place(String trader, String requestId, OrderRequest request) {
		return send(trader, requestId, request);
	}

	public Reply placeRaw(String trader, String requestId, String json) {
		return send(trader, requestId, json);
	}

	public Reply cancel(String trader, long orderId) {
		return keepTrying(() -> as(trader).delete()
			.uri("/api/traders/{trader}/orders/{id}", trader, orderId)
			.exchange((request, response) -> reply(response)));
	}

	public LocalDate today() {
		return anyone.get().uri("/api/market").retrieve().body(Market.class).today();
	}

	public List<OpenLot> lots(String trader) {
		return List.of(as(trader).get().uri("/api/traders/{trader}/lots", trader).retrieve().body(OpenLot[].class));
	}

	public News news() {
		return anyone.get().uri("/api/prices").retrieve().body(News.class);
	}

	private Reply send(String trader, String requestId, Object body) {
		Reply reply = keepTrying(() -> as(trader).post()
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

	/** The headline is null when there's no news. */
	public record News(Map<Snack, Long> pricesInCents, Headline headline) {
	}

	public record OpenLot(Snack snack, LocalDate acquiredOn, long costInCents, long quantity) {
	}

	public record Reply(int status, Optional<OrderView> order) {
	}

}
