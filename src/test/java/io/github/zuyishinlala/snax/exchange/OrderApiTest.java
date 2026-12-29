package io.github.zuyishinlala.snax.exchange;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.bots.ExchangeClient.Reply;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;

class OrderApiTest extends IntegrationTest {

	@Test
	void placedOrderWaitsUntilSomeoneTradesWithIt() {
		Reply sell = client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));
		assertThat(sell.status()).isEqualTo(201);
		assertThat(sell.order().orElseThrow().status()).isEqualTo(OrderStatus.OPEN);

		OrderView buy = client.place("ben", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 210, 12)).order().orElseThrow();

		assertThat(buy.status()).isEqualTo(OrderStatus.OPEN);
		assertThat(buy.remaining()).isEqualTo(7);
		assertThat(buy.fills()).extracting(OrderView.Fill::priceInCents).containsExactly(205L);
		assertThat(exchange.get("ana", sell.order().get().id()).status()).isEqualTo(OrderStatus.FILLED);
		assertGoldenRulesHold();
	}

	@Test
	void ordersForDifferentSnacksNeverMeet() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));

		client.place("ben", "b1", OrderRequest.limit(Snack.TACO, Side.BUY, 210, 5));

		assertThat(count("trades")).isZero();
	}

	@Test
	void marketOrderNeverWaits() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));

		OrderView buy = client.place("ben", "b1", OrderRequest.market(Snack.BOBA, Side.BUY, 8)).order().orElseThrow();

		assertThat(buy.status()).isEqualTo(OrderStatus.CANCELLED);
		assertThat(buy.remaining()).isEqualTo(3);
		assertGoldenRulesHold();
	}

	@Test
	void repeatedRequestReturnsTheFirstOrder() {
		OrderRequest request = OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5);
		Reply first = client.place("ana", "s1", request);

		Reply second = client.place("ana", "s1", request);

		assertThat(second.status()).isEqualTo(200);
		assertThat(second.order()).isEqualTo(first.order());
		assertThat(count("orders")).isEqualTo(1);
	}

	@Test
	void sameRequestIdForADifferentOrderIsAConflict() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));

		assertThat(client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 6)).status()).isEqualTo(409);
		assertThat(client.place("ana", "s1", OrderRequest.limit(Snack.TACO, Side.SELL, 205, 5)).status()).isEqualTo(409);
		assertThat(client.place("ben", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5)).status()).isEqualTo(201);
	}

	@Test
	void sameRequestSentAtTheSameMomentCreatesOneOrder() throws Exception {
		List<Callable<Reply>> copies = new ArrayList<>();
		for (int copy = 0; copy < 16; copy++) {
			copies.add(() -> client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5)));
		}

		List<Reply> replies = inParallel(copies);

		assertThat(replies).filteredOn(reply -> reply.status() == 201).hasSize(1);
		assertThat(replies).filteredOn(reply -> reply.status() == 200).hasSize(15);
		assertThat(replies).extracting(reply -> reply.order().orElseThrow().id()).doesNotContainNull()
			.containsOnly(replies.getFirst().order().orElseThrow().id());
		assertThat(count("orders")).isEqualTo(1);
	}

	@Test
	void cancelledOrderNeverTradesAndCancellingTwiceIsFine() {
		long id = client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5)).order().orElseThrow().id();

		assertThat(client.cancel("ana", id).order().orElseThrow().status()).isEqualTo(OrderStatus.CANCELLED);
		assertThat(client.cancel("ana", id).status()).isEqualTo(200);

		client.place("ben", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 210, 5));
		assertThat(count("trades")).isZero();
	}

	@Test
	void filledOrderCannotBeCancelled() {
		long id = client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5)).order().orElseThrow().id();
		client.place("ben", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 210, 5));

		assertThat(client.cancel("ana", id).status()).isEqualTo(409);
	}

	@Test
	void tradersOnlyFindTheirOwnOrders() {
		long id = client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5)).order().orElseThrow().id();

		assertThat(client.cancel("ben", id).status()).isEqualTo(404);
		assertThat(client.place("nobody", "x", OrderRequest.market(Snack.BOBA, Side.BUY, 1)).status()).isEqualTo(401);
		assertThat(exchange.get("ana", id).status()).isEqualTo(OrderStatus.OPEN);
	}

	@Test
	void errorsSayWhichFieldIsWrong() {
		RestTestClient.bindToServer()
			.baseUrl(url)
			.defaultHeaders(headers -> headers.setBasicAuth("ana", PASSWORD))
			.build()
			.post()
			.uri("/api/traders/ana/orders")
			.header("Idempotency-Key", " ")
			.contentType(MediaType.APPLICATION_JSON)
			.body("""
					{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":0}""")
			.exchange()
			.expectStatus().isBadRequest()
			.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
			.expectBody()
			.jsonPath("$.errors.quantity").isEqualTo("must be greater than 0")
			.jsonPath("$.errors['Idempotency-Key']").isEqualTo("must have 1 to 100 characters");
	}

	@Test
	void bookRebuiltFromTheDatabaseKeepsEveryonesPlaceInLine() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 210, 5));
		client.place("ben", "s2", OrderRequest.limit(Snack.BOBA, Side.SELL, 210, 5));
		client.place("cy", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 210, 2));

		exchange.reloadBooks();

		OrderView buy = client.place("cy", "b2", OrderRequest.limit(Snack.BOBA, Side.BUY, 210, 4)).order().orElseThrow();
		assertThat(buy.fills()).extracting(OrderView.Fill::quantity).containsExactly(3L, 1L);
		assertGoldenRulesHold();
	}

	@Test
	void failureWhileSavingATradeUndoesTheWholeOrder() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));
		client.place("ana", "s2", OrderRequest.limit(Snack.BOBA, Side.SELL, 206, 5));
		OrderRequest buy = OrderRequest.limit(Snack.BOBA, Side.BUY, 210, 10);

		jdbc.sql("alter table trades add constraint fail_second_trade check (price_in_cents <> 206)").update();
		try {
			assertThat(client.place("ben", "b1", buy).status()).isEqualTo(500);
		}
		finally {
			jdbc.sql("alter table trades drop constraint fail_second_trade").update();
		}
		assertThat(count("trades")).isZero();
		assertThat(count("orders")).isEqualTo(2);

		Reply retry = client.place("ben", "b1", buy);
		assertThat(retry.status()).isEqualTo(201);
		assertThat(retry.order().orElseThrow().fills()).hasSize(2);
		assertGoldenRulesHold();
	}

	@Test
	void randomOrdersFromManyThreadsAddUp() throws Exception {
		long seed = Long.getLong("snax.seed", System.nanoTime());
		System.out.println("OrderApiTest seed: " + seed);
		List<Callable<Reply>> threads = new ArrayList<>();
		for (int thread = 0; thread < 8; thread++) {
			String trader = List.of("ana", "ben", "cy").get(thread % 3);
			String prefix = "t" + thread + "-";
			Random random = new Random(seed + thread);
			threads.add(() -> {
				Reply last = null;
				for (int i = 0; i < 150; i++) {
					Snack snack = Snack.values()[random.nextInt(2)];
					Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
					long quantity = 1 + random.nextInt(10);
					last = client.place(trader, prefix + i, random.nextInt(10) == 0
							? OrderRequest.market(snack, side, quantity)
							: OrderRequest.limit(snack, side, 195 + random.nextInt(11), quantity));
					assertThat(last.status()).as("seed %d", seed).isEqualTo(201);
					if (random.nextInt(4) == 0) {
						client.cancel(trader, last.order().orElseThrow().id());
					}
				}
				return last;
			});
		}

		inParallel(threads);

		assertThat(count("orders")).isEqualTo(1_200);
		assertThat(count("trades")).isPositive();
		assertGoldenRulesHold();
	}

	private static <T> List<T> inParallel(List<Callable<T>> work) throws Exception {
		try (ExecutorService threads = Executors.newFixedThreadPool(work.size())) {
			List<T> results = new ArrayList<>();
			for (Future<T> result : threads.invokeAll(work)) {
				results.add(result.get());
			}
			return results;
		}
	}

}
