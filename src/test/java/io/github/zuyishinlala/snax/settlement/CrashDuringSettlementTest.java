package io.github.zuyishinlala.snax.settlement;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.SnaxApplication;
import io.github.zuyishinlala.snax.market.MarketClock;

/** Runs the app as its own process, so the test can kill it the way a power cut would. */
class CrashDuringSettlementTest extends IntegrationTest {

	private static final int TRADES = 3_000;

	@Autowired
	PostgreSQLContainer postgres;

	@Autowired
	KafkaContainer kafka;

	@Autowired
	MarketClock clock;

	@Test
	void killedHalfwayThroughSettlementAndRestartedSettlesEachTradeOnce() throws Exception {
		createTrades();
		clock.startNextDay();

		Process first = startApp("first", 0);
		try {
			waitUntilApp(first, () -> settled() >= 200);
		}
		finally {
			first.destroyForcibly().waitFor();
		}
		long settledBeforeTheCrash = settled();
		System.out.println("Killed the app after " + settledBeforeTheCrash + " of " + TRADES + " trades");
		assertThat(settledBeforeTheCrash).as("the crash must land halfway").isLessThan(TRADES);
		assertGoldenRulesHold();

		int port = freePort();
		Process second = startApp("second", port);
		try {
			waitUntilApp(second, () -> isReady(port));
			assertThat(settled()).as("it takes orders before it has caught up on settlement").isLessThan(TRADES);
			waitUntilApp(second, () -> settled() == TRADES);
		}
		finally {
			second.destroy();
			if (!second.waitFor(20, TimeUnit.SECONDS)) {
				second.destroyForcibly().waitFor();
			}
		}

		waitForMessages();
		assertThat(count("ledger_entries where trade_id is not null")).isEqualTo(TRADES);
		assertThat(ledger.balances("ben")).containsEntry("CASH", 700_000L).containsEntry("BOBA", 4_000L);
		assertThat(ledger.balances("seller")).containsEntry("CASH", 300_000L).containsEntry("BOBA", 0L);
		assertGoldenRulesHold();
	}

	private void createTrades() {
		open("seller", 0, TRADES);
		jdbc.sql("""
				with sell as (
				    insert into orders (trader_id, request_id, snack, side, type, limit_price_in_cents, quantity,
				                        remaining, status)
				    select id, 'all', 'BOBA', 'SELL', 'LIMIT', 100, :trades, 0, 'FILLED' from traders
				    where name = 'seller' returning id),
				buy as (
				    insert into orders (trader_id, request_id, snack, side, type, limit_price_in_cents, quantity,
				                        remaining, status)
				    select id, 'all', 'BOBA', 'BUY', 'LIMIT', 100, :trades, 0, 'FILLED' from traders
				    where name = 'ben' returning id)
				insert into trades (snack, buy_order_id, sell_order_id, price_in_cents, quantity, trade_day)
				select 'BOBA', buy.id, sell.id, 100, 1, :today from buy, sell, generate_series(1, :trades)
				""").param("trades", TRADES).param("today", FIRST_DAY).update();
		jdbc.sql("""
				insert into settlements (trade_id, snack, buyer_id, seller_id, price_in_cents, quantity, trade_day, settles_on)
				select t.id, t.snack, buy.trader_id, sell.trader_id, t.price_in_cents, t.quantity, t.trade_day, t.trade_day + 1
				from trades t join orders buy on buy.id = t.buy_order_id join orders sell on sell.id = t.sell_order_id
				""").update();
	}

	private Process startApp(String name, int port) throws Exception {
		File log = Path.of("target", "crash-test-" + name + ".log").toFile();
		return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
				System.getProperty("java.class.path"), SnaxApplication.class.getName(), "--server.port=" + port,
				"--snax.market.running=true", "--snax.market.day-length=1h", "--snax.prices.built-in=false",
				"--spring.docker.compose.enabled=false",
				"--spring.datasource.url=" + postgres.getJdbcUrl(),
				"--spring.datasource.username=" + postgres.getUsername(),
				"--spring.datasource.password=" + postgres.getPassword(),
				"--spring.kafka.bootstrap-servers=" + kafka.getBootstrapServers())
			.redirectErrorStream(true)
			.redirectOutput(log)
			.start();
	}

	private static int freePort() throws IOException {
		try (ServerSocket socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}

	private static boolean isReady(int port) {
		try {
			return RestClient.create("http://localhost:" + port)
				.get()
				.uri("/actuator/health")
				.exchange((request, response) -> response.getStatusCode().is2xxSuccessful());
		}
		catch (ResourceAccessException e) {
			return false;
		}
	}

	private long settled() {
		return count("settlements where status = 'SETTLED'");
	}

	private static void waitUntilApp(Process app, BooleanSupplier done) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
		while (!done.getAsBoolean()) {
			assertThat(app.isAlive()).as("the app is running; see target/crash-test-*.log").isTrue();
			assertThat(Instant.now()).as("time ran out").isBefore(deadline);
			Thread.sleep(2);
		}
	}

}
