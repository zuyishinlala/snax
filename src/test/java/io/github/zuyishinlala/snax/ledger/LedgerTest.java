package io.github.zuyishinlala.snax.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.ledger.Ledger.Posting;

class LedgerTest extends IntegrationTest {

	@Autowired
	TransactionTemplate transaction;

	@Test
	void entryThatDoesNotBalanceIsRefusedByTheDatabase() {
		long trade = tradeFiveBoba();

		assertThatThrownBy(() -> transaction.executeWithoutResult(status -> ledger.recordTrade(FIRST_DAY, "short", trade,
				List.of(new Posting(account("ben", "CASH"), -1_025), new Posting(account("ana", "CASH"), 1_024)))))
			.hasStackTraceContaining("does not balance");

		assertThat(count("ledger_entries where trade_id is not null")).isZero();
		assertGoldenRulesHold();
	}

	@Test
	void cashCannotBeBalancedWithShares() {
		long trade = tradeFiveBoba();

		assertThatThrownBy(() -> transaction.executeWithoutResult(status -> ledger.recordTrade(FIRST_DAY, "mixed", trade,
				List.of(new Posting(account("ben", "CASH"), -5), new Posting(account("ben", "BOBA"), 5)))))
			.hasStackTraceContaining("does not balance");
	}

	@Test
	void ledgerRowsCannotBeChangedOrDeleted() {
		assertThatThrownBy(() -> jdbc.sql("update postings set amount = amount * 2").update())
			.hasStackTraceContaining("never changed or deleted");
		assertThatThrownBy(() -> jdbc.sql("delete from ledger_entries").update())
			.hasStackTraceContaining("never changed or deleted");
	}

	private long tradeFiveBoba() {
		client.place("ana", "s1", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));
		return client.place("ben", "b1", OrderRequest.limit(Snack.BOBA, Side.BUY, 205, 5))
			.order().orElseThrow().fills().getFirst().tradeId();
	}

	private long account(String trader, String asset) {
		return jdbc.sql("""
				select a.id from accounts a join traders t on t.id = a.trader_id
				where t.name = :trader and a.asset = :asset
				""").param("trader", trader).param("asset", asset).query(Long.class).single();
	}

}
