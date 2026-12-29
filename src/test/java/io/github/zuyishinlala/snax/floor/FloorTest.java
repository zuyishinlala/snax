package io.github.zuyishinlala.snax.floor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClient;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.floor.FloorController.Floor;
import io.github.zuyishinlala.snax.floor.FloorController.Level;
import io.github.zuyishinlala.snax.floor.Leaderboard.Standing;
import io.github.zuyishinlala.snax.market.MarketClock;
import io.github.zuyishinlala.snax.settlement.Settlement;

class FloorTest extends IntegrationTest {

	@Autowired
	Leaderboard leaderboard;

	@Autowired
	MarketClock clock;

	@Autowired
	Settlement settlement;

	@Test
	void showsTheBestPricesFirstAndAddsUpOrdersAtTheSamePrice() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 210, 5));
		client.place("ben", "s2", OrderRequest.limit(Snack.BOBA, Side.SELL, 210, 7));
		client.place("ben", "s3", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 1));
		client.place("cy", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 190, 2));
		client.place("cy", "b2", OrderRequest.limit(Snack.BOBA, Side.BUY, 200, 3));
		client.place("cy", "b3", OrderRequest.limit(Snack.TACO, Side.BUY, 200, 9));

		Floor floor = floor("BOBA");

		assertThat(floor.book().sellers()).containsExactly(new Level(Side.SELL, 205, 1), new Level(Side.SELL, 210, 12));
		assertThat(floor.book().buyers()).containsExactly(new Level(Side.BUY, 200, 3), new Level(Side.BUY, 190, 2));
		assertThat(floor.today()).isEqualTo(FIRST_DAY);
		assertThat(floor.trades()).isEmpty();
		assertThat(floor("TACO").book().buyers()).containsExactly(new Level(Side.BUY, 200, 9));
	}

	@Test
	void gainsCountSharesAtTodaysPriceAndAddUpToZero() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 150, 10));
		client.place("ben", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 150, 10));
		waitForMessages();
		clock.startNextDay();
		settlement.settleDue();

		Map<Snack, Long> prices = Map.of(Snack.BOBA, 200L);

		assertThat(leaderboard.standings(prices)).containsExactly(new Standing("ben", 500), new Standing("ana", -500));
		assertThat(floor("BOBA").trades()).hasSize(1);
	}

	@Test
	void unknownSnackIsRefused() {
		int status = RestClient.create(url)
			.get()
			.uri("/api/floor?snack=SUSHI")
			.exchange((request, response) -> response.getStatusCode().value());

		assertThat(status).isEqualTo(400);
	}

	private Floor floor(String snack) {
		Floor floor = RestClient.create(url).get().uri("/api/floor?snack=" + snack).retrieve().body(Floor.class);
		assertThat(floor.prices().pricesInCents().keySet().stream().map(Snack::name).collect(Collectors.toSet()))
			.contains("BOBA", "TACO", "RAMEN", "MOCHI", "NACHO", "FRIES");
		return floor;
	}

}
