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
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.bots.DoubleDipper;
import io.github.zuyishinlala.snax.bots.PickyEater;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.exchange.OrderView.SettlementStatus;
import io.github.zuyishinlala.snax.market.MarketClock;

class SettlementTest extends IntegrationTest {

	@Autowired
	Settlement settlement;

	@Autowired
	MarketClock clock;

	@Autowired
	KafkaListenerEndpointRegistry listeners;

	@Test
	void cashAndSharesMoveOnTheNextMarketDay() {
		trade("ana", "ben", 205, 5);

		settlement.settleDue();
		assertThat(ledger.balances("ben")).containsEntry("CASH", 1_000_000L).containsEntry("BOBA", 1_000L);
		assertThat(settlementOfTheOnlyFill("ben")).isEqualTo(SettlementStatus.PENDING);

		nextDay();
		assertThat(settlementOfTheOnlyFill("ben")).isEqualTo(SettlementStatus.SETTLED);
		assertThat(ledger.balances("ben")).containsEntry("CASH", 998_975L).containsEntry("BOBA", 1_005L);
		assertThat(ledger.balances("ana")).containsEntry("CASH", 1_001_025L).containsEntry("BOBA", 995L);
		assertGoldenRulesHold();
	}

	@Test
	void tradeHeardAboutAfterItsDayEndedStillSettlesOnTheNextOne() {
		MessageListenerContainer listener = listeners.getListenerContainer("settlement");
		listener.stop();
		try {
			trade("ana", "ben", 205, 5);
			clock.startNextDay();
			settlement.settleDue();
			assertThat(count("settlements")).isZero();
		}
		finally {
			listener.start();
		}

		waitUntil("the trade to settle", () -> count("settlements where status = 'SETTLED'") == 1);
		waitForMessages();
		assertThat(count("ledger_entries where trade_id is not null and market_day = date '2026-01-02'")).isEqualTo(1);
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
			assertThat(count("settlements where status = 'PENDING'")).as("after attempt %d", attempt).isEqualTo(1);
		}
		nextDay();

		assertThat(count("settlements where status = 'CANCELLED'")).isEqualTo(1);
		assertThat(settlementOfTheOnlyFill("broke")).isEqualTo(SettlementStatus.CANCELLED);
		assertThat(ledger.balances("broke")).containsEntry("CASH", 1_024L).containsEntry("BOBA", 0L);
		assertThat(ledger.balances("ana")).containsEntry("CASH", 1_000_000L).containsEntry("BOBA", 1_000L);
		assertGoldenRulesHold();
	}

	@Test
	void sellerWithoutTheSharesSettlesOnceTheyArrive() {
		open("empty", 1_000_000, 0);
		trade("empty", "ben", 205, 5);
		nextDay();
		assertThat(count("settlements where status = 'PENDING'")).isEqualTo(1);

		trade("ana", "empty", 200, 5);
		nextDay();
		nextDay();

		assertThat(count("settlements where status = 'SETTLED'")).isEqualTo(2);
		assertThat(ledger.balances("empty")).containsEntry("CASH", 1_000_025L).containsEntry("BOBA", 0L);
		assertGoldenRulesHold();
	}

	@Test
	void oneTradeThatCannotBeSettledDoesNotHoldUpTheOthers() {
		trade("ana", "ben", 205, 5);
		trade("cy", "ben", 205, 7);
		jdbc.sql("alter table settlements add constraint never_five check (status <> 'SETTLED' or quantity <> 5)").update();
		try {
			nextDay();
		}
		finally {
			jdbc.sql("alter table settlements drop constraint never_five").update();
		}

		assertThat(ledger.balances("ana")).containsEntry("BOBA", 1_000L);
		assertThat(ledger.balances("cy")).containsEntry("BOBA", 993L);
		assertGoldenRulesHold();
	}

	@Test
	void failureBetweenTheTwoWritesMovesNothing() {
		trade("ana", "ben", 205, 5);
		jdbc.sql("alter table settlements add constraint never_settles check (status <> 'SETTLED')").update();
		try {
			nextDay();
			assertThat(ledger.balances("ben")).containsEntry("CASH", 1_000_000L).containsEntry("BOBA", 1_000L);
			assertThat(count("ledger_entries where trade_id is not null")).isZero();
		}
		finally {
			jdbc.sql("alter table settlements drop constraint never_settles").update();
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
		waitForMessages();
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
		assertThat(count("settlements where status <> 'SETTLED'")).isZero();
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

		assertThat(count("settlements where status = 'SETTLED'")).as("seed %d", seed).isPositive();
		assertThat(rules.violations()).as("seed %d", seed).isEmpty();
	}

	private SettlementStatus settlementOfTheOnlyFill(String buyer) {
		long order = jdbc.sql("select o.id from orders o join traders t on t.id = o.trader_id where t.name = :name")
			.param("name", buyer)
			.query(Long.class)
			.single();
		assertThat(exchange.get(buyer, order).fills()).hasSize(1);
		return exchange.get(buyer, order).fills().getFirst().settlement();
	}

	private void trade(String seller, String buyer, long price, long quantity) {
		String id = "r" + count("orders");
		client.place(seller, id, OrderRequest.limit(Snack.BOBA, Side.SELL, price, quantity));
		client.place(buyer, id + "b", OrderRequest.limit(Snack.BOBA, Side.BUY, price, quantity));
	}

	private void nextDay() {
		waitForMessages();
		clock.startNextDay();
		settlement.settleDue();
		waitForMessages();
	}

}
