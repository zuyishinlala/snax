package io.github.zuyishinlala.snax.prices;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Random;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.prices.CircuitBreaker.State;
import io.github.zuyishinlala.snax.prices.SnackPrices.Prices;

class SnackPricesTest {

	private static final Duration OPEN_FOR = Duration.ofSeconds(10);

	private final FakeClock clock = new FakeClock();

	private SnackPriceServer server;

	private SnackPrices prices;

	@BeforeEach
	void startServer() throws Exception {
		server = new SnackPriceServer(0, new Random(1));
		prices = new SnackPrices("http://localhost:" + server.port(), new CircuitBreaker("test", 2, OPEN_FOR, clock));
	}

	@AfterEach
	void stopServer() {
		server.close();
	}

	@Test
	void pricesAreLiveWhileTheServiceWorks() {
		Prices latest = prices.latest();

		assertThat(latest.live()).isTrue();
		assertThat(latest.headline()).isIn(Headline.ALL);
		assertThat(latest.pricesInCents()).containsOnlyKeys(Snack.values());
	}

	@Test
	void slowServiceIsLeftAloneUntilItHasHadTimeToRecover() {
		Prices before = prices.latest();
		server.misbehave(5_000, 0);
		assertThat(prices.latest()).isEqualTo(new Prices(before.pricesInCents(), before.headline(), false, State.CLOSED));
		assertThat(prices.latest()).isEqualTo(new Prices(before.pricesInCents(), before.headline(), false, State.OPEN));

		server.misbehave(0, 0);
		assertThat(prices.latest().live()).as("still waiting, so it doesn't notice yet").isFalse();
		clock.pass(OPEN_FOR);
		assertThat(prices.latest().live()).isTrue();
		assertThat(prices.latest().breaker()).isEqualTo(State.CLOSED);
	}

	@Test
	void serviceThatAnswersWithErrorsOrNotAtAllStillLeavesUsAPrice() {
		server.misbehave(0, 100);
		assertThat(prices.latest().live()).isFalse();
		server.close();
		assertThat(prices.latest().live()).isFalse();
		assertThat(prices.latest().pricesInCents()).containsOnlyKeys(Snack.values());
	}

}
