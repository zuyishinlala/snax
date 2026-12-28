package io.github.zuyishinlala.snax.ledger;

import java.time.LocalDate;
import java.util.Set;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.market.MarketClock;
import io.github.zuyishinlala.snax.tax.TaxLots;

/** Gives every trader without accounts $10,000 and 1,000 shares of each snack. */
@Component
public class OpeningBalances implements ApplicationRunner {

	private static final long CASH_IN_CENTS = 1_000_000;

	private static final long SHARES_OF_EACH_SNACK = 1_000;

	private static final long COST_IN_CENTS = 200;

	/** These two show what a holding period does to the tax report, so every share they sell must be one they bought. */
	private static final Set<String> CASH_ONLY = Set.of("flipper", "hoarder");

	private final JdbcClient jdbc;

	private final TransactionTemplate transaction;

	private final Ledger ledger;

	private final TaxLots lots;

	private final MarketClock clock;

	OpeningBalances(JdbcClient jdbc, TransactionTemplate transaction, Ledger ledger, TaxLots lots, MarketClock clock) {
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.ledger = ledger;
		this.lots = lots;
		this.clock = clock;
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
			.forEach(trader -> open(trader, CASH_IN_CENTS, CASH_ONLY.contains(trader) ? 0 : SHARES_OF_EACH_SNACK));
	}

	public void open(String trader, long cashInCents, long sharesOfEachSnack) {
		transaction.executeWithoutResult(status -> {
			long traderId = ledger.openAccounts(trader, cashInCents, sharesOfEachSnack);
			if (sharesOfEachSnack > 0) {
				LocalDate today = clock.today();
				for (Snack snack : Snack.values()) {
					lots.addOpeningLot(traderId, snack.name(), today, COST_IN_CENTS, sharesOfEachSnack);
				}
			}
		});
	}

}
