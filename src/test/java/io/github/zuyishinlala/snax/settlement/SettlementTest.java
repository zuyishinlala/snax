package io.github.zuyishinlala.snax.settlement;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.bots.DoubleDipper;
import io.github.zuyishinlala.snax.bots.PickyEater;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.market.MarketClock;

class SettlementTest extends IntegrationTest {

	@Autowired
	Settlement settlement;

	@Autowired
	MarketClock clock;

	@Test
	void cashAndSharesMoveOnTheNextMarketDay() {
		trade("ana", "ben", 205, 5);

		settlement.settleDue();
		assertThat(ledger.balances("ben")).containsEntry("CASH", 1_000_000L).containsEntry("BOBA", 1_000L);

		nextDay();
		assertThat(ledger.balances("ben")).containsEntry("CASH", 998_975L).containsEntry("BOBA", 1_005L);
		assertThat(ledger.balances("ana")).containsEntry("CASH", 1_001_025L).containsEntry("BOBA", 995L);
		assertGoldenRulesHold();
	}

	@Test
	void settlingAgainChangesNothing() {
		trade("ana", "ben", 205, 5);
		nextDay();

		settlement.settleDue();
		nextDay();

		assertThat(ledger.balances("ben")).containsEntry("CASH", 998_975L);
		assertThat(count("ledger_entries where trade_id is not null")).isEqualTo(1);
	}

	@Test
	void buyerWithoutTheCashGetsThreeMoreDaysAndThenTheTradeIsCancelled() {
		open("broke", 1_024, 0);
		trade("ana", "broke", 205, 5);

		for (int attempt = 1; attempt <= 3; attempt++) {
			nextDay();
			assertThat(count("trades where settlement = 'PENDING'")).as("after attempt %d", attempt).isEqualTo(1);
		}
		nextDay();

		assertThat(count("trades where settlement = 'CANCELLED'")).isEqualTo(1);
		assertThat(ledger.balances("broke")).containsEntry("CASH", 1_024L).containsEntry("BOBA", 0L);
		assertThat(ledger.balances("ana")).containsEntry("CASH", 1_000_000L).containsEntry("BOBA", 1_000L);
		assertGoldenRulesHold();
	}

	@Test
	void sellerWithoutTheSharesSettlesOnceTheyArrive() {
		open("empty", 0, 0);
		trade("empty", "ben", 205, 5);
		nextDay();
		assertThat(count("trades where settlement = 'PENDING'")).isEqualTo(1);

		jdbc.sql("""
				with entry as (insert into ledger_entries (market_day, description)
				               values (current_date, 'Gift of 5 BOBA') returning id)
				insert into postings (entry_id, account_id, amount)
				select entry.id, a.id, case when t.name = 'empty' then 5 else -5 end
				from entry, accounts a join traders t on t.id = a.trader_id
				where a.asset = 'BOBA' and t.name in ('empty', 'cy')
				""").update();
		nextDay();

		assertThat(count("trades where settlement = 'SETTLED'")).isEqualTo(1);
		assertThat(ledger.balances("empty")).containsEntry("CASH", 1_025L).containsEntry("BOBA", 0L);
		assertGoldenRulesHold();
	}

	@Test
	void failureBetweenTheTwoWritesMovesNothing() {
		trade("ana", "ben", 205, 5);
		jdbc.sql("alter table trades add constraint never_settles check (settlement <> 'SETTLED')").update();
		try {
			nextDay();
			assertThat(ledger.balances("ben")).containsEntry("CASH", 1_000_000L).containsEntry("BOBA", 1_000L);
			assertThat(count("ledger_entries where trade_id is not null")).isZero();
		}
		finally {
			jdbc.sql("alter table trades drop constraint never_settles").update();
		}

		settlement.settleDue();
		assertThat(ledger.balances("ben")).containsEntry("CASH", 998_975L);
		assertGoldenRulesHold();
	}

	@Test
	void settlementRunsAtTheSameTimeNeverSettleATradeTwice() throws Exception {
		for (int i = 0; i < 100; i++) {
			trade("ana", "ben", 205, 1);
			trade("ben", "ana", 205, 1);
		}
		clock.startNextDay();

		try (ExecutorService threads = Executors.newFixedThreadPool(4)) {
			List<Future<?>> runs = new ArrayList<>();
			for (int run = 0; run < 4; run++) {
				runs.add(threads.submit(settlement::settleDue));
			}
			for (Future<?> run : runs) {
				run.get();
			}
		}

		assertThat(count("ledger_entries where trade_id is not null")).isEqualTo(200);
		assertThat(count("trades where settlement <> 'SETTLED'")).isZero();
		assertThat(ledger.balances("ben")).containsEntry("CASH", 1_000_000L).containsEntry("BOBA", 1_000L);
		assertGoldenRulesHold();
	}

	@Test
	void severalDaysOfBotsKeepEveryGoldenRule() {
		long seed = Long.getLong("snax.seed", System.nanoTime());
		System.out.println("SettlementTest seed: " + seed);
		DoubleDipper dipper = new DoubleDipper(new Random(seed));
		PickyEater eater = new PickyEater(new Random(seed + 1));

		for (int day = 0; day < 5; day++) {
			for (int order = 0; order < 60; order++) {
				dipper.act(client);
				eater.act(client);
			}
			nextDay();
		}

		assertThat(count("trades where settlement = 'SETTLED'")).as("seed %d", seed).isPositive();
		assertThat(rules.violations()).as("seed %d", seed).isEmpty();
	}

	private void trade(String seller, String buyer, long price, long quantity) {
		String id = "r" + count("orders");
		client.place(seller, id, OrderRequest.limit(Snack.BOBA, Side.SELL, price, quantity));
		client.place(buyer, id + "b", OrderRequest.limit(Snack.BOBA, Side.BUY, price, quantity));
	}

	private void nextDay() {
		clock.startNextDay();
		settlement.settleDue();
	}

}
