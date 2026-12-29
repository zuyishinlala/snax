package io.github.zuyishinlala.snax;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.zuyishinlala.snax.bots.ExchangeClient;
import io.github.zuyishinlala.snax.exchange.Exchange;
import io.github.zuyishinlala.snax.ledger.Ledger;
import io.github.zuyishinlala.snax.ledger.OpeningBalances;
import io.github.zuyishinlala.snax.rules.GoldenRules;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "snax.market.running=false")
public abstract class IntegrationTest {

	protected static final LocalDate FIRST_DAY = LocalDate.of(2026, 1, 1);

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
		client = new ExchangeClient(url);
		jdbc.sql("truncate traders restart identity cascade").update();
		jdbc.sql("insert into accounts (asset) select unnest(array[:assets])").param("assets", ASSETS).update();
		jdbc.sql("update market_day set today = :day").param("day", FIRST_DAY).update();
		for (String trader : List.of("ana", "ben", "cy", "double-dipper", "picky-eater", "butterfingers")) {
			open(trader, 1_000_000, 1_000);
		}
		exchange.reloadBooks();
	}

	protected long count(String fromAndWhere) {
		return jdbc.sql("select count(*) from " + fromAndWhere).query(Long.class).single();
	}

	protected void open(String trader, long cashInCents, long sharesOfEachSnack) {
		jdbc.sql("insert into traders (name) values (:name)").param("name", trader).update();
		openingBalances.open(trader, cashInCents, sharesOfEachSnack);
	}

	protected void assertGoldenRulesHold() {
		assertThat(rules.violations()).isEmpty();
	}

}
