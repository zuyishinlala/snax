package io.github.zuyishinlala.snax.ledger;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Gives every trader without accounts $10,000 and 1,000 shares of each snack. */
@Component
class OpeningBalances implements ApplicationRunner {

	private static final long CASH_IN_CENTS = 1_000_000;

	private static final long SHARES_OF_EACH_SNACK = 1_000;

	private final JdbcClient jdbc;

	private final Ledger ledger;

	OpeningBalances(JdbcClient jdbc, Ledger ledger) {
		this.jdbc = jdbc;
		this.ledger = ledger;
	}

	@Override
	public void run(ApplicationArguments args) {
		jdbc.sql("""
				select name from traders t
				where not exists (select 1 from accounts a where a.trader_id = t.id)
				order by id
				""")
			.query(String.class)
			.list()
			.forEach(trader -> ledger.openAccounts(trader, CASH_IN_CENTS, SHARES_OF_EACH_SNACK));
	}

}
