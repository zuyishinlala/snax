package io.github.zuyishinlala.snax;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import io.github.zuyishinlala.snax.bots.ExchangeClient;
import io.github.zuyishinlala.snax.exchange.Exchange;
import io.github.zuyishinlala.snax.ledger.Ledger;
import io.github.zuyishinlala.snax.ledger.OpeningBalances;
import io.github.zuyishinlala.snax.rules.GoldenRules;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
		"snax.market.running=false", "snax.outbox.pause=20ms", "snax.prices.built-in=false",
		"snax.prices.url=http://localhost:1", "snax.food-fight.length=2s" })
public abstract class IntegrationTest {

	protected static final LocalDate FIRST_DAY = LocalDate.of(2026, 1, 1);

	protected static final String PASSWORD = "snacks";

	/** The weakest setting, because these tests make thousands of logins. */
	private static final String PASSWORD_HASH = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD);

	/** Shared, because each one signs its traders in. */
	private static final Map<String, ExchangeClient> CLIENTS = new ConcurrentHashMap<>();

	private static final List<String> ASSETS = List.of("CASH", "BOBA", "TACO", "RAMEN", "MOCHI", "NACHO", "FRIES");

	@Autowired
	protected JdbcClient jdbc;

	@Autowired
	protected Exchange exchange;

	@Autowired
	protected Ledger ledger;

	@Autowired
	private OpeningBalances openingBalances;

	@Autowired
	protected GoldenRules rules;

	protected ExchangeClient client;

	protected String url;

	@BeforeEach
	void startEmpty(@LocalServerPort int port) {
		url = "http://localhost:" + port;
		client = CLIENTS.computeIfAbsent(url, address -> new ExchangeClient(address, PASSWORD));
		emptyTables();
		jdbc.sql("insert into accounts (asset) select unnest(array[:assets])").param("assets", ASSETS).update();
		jdbc.sql("update market_day set today = :day").param("day", FIRST_DAY).update();
		for (String trader : List.of("ana", "ben", "cy", "double-dipper", "picky-eater", "butterfingers")) {
			open(trader, 1_000_000, 1_000);
		}
		jdbc.sql("insert into logins (name, password_hash, role) values ('operations', :hash, 'OPERATIONS')")
			.param("hash", PASSWORD_HASH)
			.update();
		exchange.reloadBooks();
	}

	/** The last test's messages may still be arriving, and PostgreSQL can pick this truncate as the one to cancel. */
	private void emptyTables() {
		waitUntil("the tables to be emptied", () -> {
			try {
				jdbc.sql("truncate traders, outbox cascade").update();
				return true;
			}
			catch (PessimisticLockingFailureException e) {
				return false;
			}
		});
	}

	protected long count(String fromAndWhere) {
		return jdbc.sql("select count(*) from " + fromAndWhere).query(Long.class).single();
	}

	protected void open(String trader, long cashInCents, long sharesOfEachSnack) {
		jdbc.sql("insert into traders (name) values (:name)").param("name", trader).update();
		openingBalances.open(trader, cashInCents, sharesOfEachSnack);
		jdbc.sql("""
				insert into logins (name, password_hash, role, trader_id)
				select name, :hash, 'TRADER', id from traders where name = :name
				""").param("hash", PASSWORD_HASH).param("name", trader).update();
	}

	protected void waitForMessages() {
		waitUntil("messages to arrive", () -> rules.inTransit().isEmpty());
	}

	protected static void waitUntil(String what, BooleanSupplier done) {
		Instant deadline = Instant.now().plusSeconds(30);
		while (!done.getAsBoolean()) {
			assertThat(Instant.now()).as("gave up waiting for " + what).isBefore(deadline);
			LockSupport.parkNanos(5_000_000);
		}
	}

	protected void assertGoldenRulesHold() {
		assertThat(rules.violations()).isEmpty();
	}

}
