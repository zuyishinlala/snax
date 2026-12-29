package io.github.zuyishinlala.snax.bots;

import java.io.IOException;
import java.util.Optional;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;

import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.exchange.OrderView;

public class ExchangeClient {

	private final RestClient http;

	public ExchangeClient(String baseUrl) {
		this.http = RestClient.create(baseUrl);
	}

	public Reply place(String trader, String requestId, OrderRequest request) {
		return send(trader, requestId, request);
	}

	public Reply placeRaw(String trader, String requestId, String json) {
		return send(trader, requestId, json);
	}

	public Reply cancel(String trader, long orderId) {
		return http.delete()
			.uri("/api/traders/{trader}/orders/{id}", trader, orderId)
			.exchange((request, response) -> reply(response));
	}

	private Reply send(String trader, String requestId, Object body) {
		return http.post()
			.uri("/api/traders/{trader}/orders", trader)
			.header("Idempotency-Key", requestId)
			.contentType(MediaType.APPLICATION_JSON)
			.body(body)
			.exchange((request, response) -> reply(response));
	}

	private static Reply reply(ConvertibleClientHttpResponse response) throws IOException {
		int status = response.getStatusCode().value();
		return new Reply(status, status < 300 ? Optional.ofNullable(response.bodyTo(OrderView.class)) : Optional.empty());
	}

	public record Reply(int status, Optional<OrderView> order) {
	}

}
