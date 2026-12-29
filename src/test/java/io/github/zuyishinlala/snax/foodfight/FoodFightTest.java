package io.github.zuyishinlala.snax.foodfight;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClient;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;

class FoodFightTest extends IntegrationTest {

	@Autowired
	FoodFight foodFight;

	@Test
	void onlyOperationsCanStartOneAndNothingIsLost() {
		assertThat(start("ana")).isEqualTo(403);
		assertThat(foodFight.status().running()).isFalse();

		assertThat(start("operations")).isEqualTo(202);
		assertThat(start("operations")).as("one at a time").isEqualTo(409);
		waitUntil("the listeners to stop", () -> foodFight.listenersStopped());
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));
		client.place("ben", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 205, 5));
		assertThat(rules.inTransit()).isNotEmpty();

		waitUntil("the Food Fight to end", () -> !foodFight.status().running());
		waitForMessages();
		assertThat(count("settlements")).isEqualTo(1);
		assertGoldenRulesHold();
	}

	private int start(String login) {
		return RestClient.create(url)
			.post()
			.uri("/api/operations/food-fight")
			.headers(headers -> headers.setBasicAuth(login, PASSWORD))
			.exchange((request, response) -> response.getStatusCode().value());
	}

}
