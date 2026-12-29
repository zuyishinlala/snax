package io.github.zuyishinlala.snax.bots;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;

import io.github.zuyishinlala.snax.engine.Snack;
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

	public LocalDate today() {
		return http.get().uri("/api/market").retrieve().body(Market.class).today();
	}

	public List<OpenLot> lots(String trader) {
		return List.of(http.get().uri("/api/traders/{trader}/lots", trader).retrieve().body(OpenLot[].class));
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

	private record Market(LocalDate today) {
	}

	public record OpenLot(Snack snack, LocalDate acquiredOn, long costInCents, long quantity) {
	}

	public record Reply(int status, Optional<OrderView> order) {
	}

}
