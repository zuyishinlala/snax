package io.github.zuyishinlala.snax.bots;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.github.zuyishinlala.snax.bots.ExchangeClient.Reply;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;

class ExchangeClientTest {

	private final List<String> requestIds = new ArrayList<>();

	private HttpServer server;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", this::hangUpThenFailThenWork);
		server.start();
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	@Test
	void resendsAnUnansweredOrderWithTheSameRequestId() {
		Reply reply = ExchangeClient.thatKeepsTrying(url(), "snacks").place("ana", "order-1", order());

		assertThat(reply.status()).isEqualTo(201);
		assertThat(requestIds).containsExactly("order-1", "order-1", "order-1");
	}

	@Test
	void ordinaryClientTriesOnce() {
		requestIds.add("skip the hang-up");

		assertThat(new ExchangeClient(url(), "snacks").place("ana", "order-1", order()).status()).isEqualTo(503);
		assertThat(requestIds).containsExactly("skip the hang-up", "order-1");
	}

	private void hangUpThenFailThenWork(HttpExchange exchange) throws IOException {
		requestIds.add(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
		exchange.getRequestBody().readAllBytes();
		if (requestIds.size() == 2) {
			exchange.sendResponseHeaders(503, -1);
		}
		if (requestIds.size() == 3) {
			byte[] body = """
					{"id":1,"trader":"ana","snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":5,
					"remaining":5,"status":"OPEN","fills":[]}""".getBytes();
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(201, body.length);
			exchange.getResponseBody().write(body);
		}
		exchange.close();
	}

	private String url() {
		return "http://localhost:" + server.getAddress().getPort();
	}

	private static OrderRequest order() {
		return OrderRequest.limit(Snack.BOBA, Side.BUY, 200, 5);
	}

}
