package io.github.zuyishinlala.snax.settlement;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
	MarketClock clock;

	@Test
	void killedHalfwayThroughSettlementAndRestartedSettlesEachTradeOnce() throws Exception {
		createTrades();
		clock.startNextDay();

		Process first = startApp("first");
		try {
			waitUntil(first, () -> settled() >= 200);
		}
		finally {
			first.destroyForcibly().waitFor();
		}
		long settledBeforeTheCrash = settled();
		System.out.println("Killed the app after " + settledBeforeTheCrash + " of " + TRADES + " trades");
		assertThat(settledBeforeTheCrash).as("the crash must land halfway").isLessThan(TRADES);
		assertGoldenRulesHold();

		Process second = startApp("second");
		try {
			waitUntil(second, () -> settled() == TRADES);
		}
		finally {
			second.destroyForcibly().waitFor();
		}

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
				insert into trades (snack, buy_order_id, sell_order_id, price_in_cents, quantity, trade_day, settles_on)
				select 'BOBA', buy.id, sell.id, 100, 1, :today, :today + 1 from buy, sell, generate_series(1, :trades)
				""").param("trades", TRADES).param("today", FIRST_DAY).update();
	}

	private Process startApp(String name) throws Exception {
		File log = Path.of("target", "crash-test-" + name + ".log").toFile();
		return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
				System.getProperty("java.class.path"), SnaxApplication.class.getName(), "--server.port=0",
				"--snax.market.running=true", "--snax.market.day-length=1h", "--spring.docker.compose.enabled=false",
				"--spring.datasource.url=" + postgres.getJdbcUrl(),
				"--spring.datasource.username=" + postgres.getUsername(),
				"--spring.datasource.password=" + postgres.getPassword())
			.redirectErrorStream(true)
			.redirectOutput(log)
			.start();
	}

	private long settled() {
		return count("trades where settlement = 'SETTLED'");
	}

	private static void waitUntil(Process app, BooleanSupplier done) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
		while (!done.getAsBoolean()) {
			assertThat(app.isAlive()).as("the app is running; see target/crash-test-*.log").isTrue();
			assertThat(Instant.now()).as("time ran out").isBefore(deadline);
			Thread.sleep(2);
		}
	}

}
