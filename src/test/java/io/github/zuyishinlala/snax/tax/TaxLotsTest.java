package io.github.zuyishinlala.snax.tax;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.bots.Flipper;
import io.github.zuyishinlala.snax.bots.Hoarder;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.settlement.Settlement;
import io.github.zuyishinlala.snax.tax.TaxLots.OpenLot;
import io.github.zuyishinlala.snax.tax.TaxReports.Gains;

class TaxLotsTest extends IntegrationTest {

	@Autowired
	TaxLots lots;

	@Autowired
	TaxReports reports;

	@Autowired
	Settlement settlement;

	private int requests;

	/**
	 * By hand: 15 shares sold at $4. FIFO sells 10 that cost $2 (399 days, $20 long) and 5 that cost $3 (200 days, $5
	 * short). HIFO sells 10 that cost $3 ($10 short) and 5 that cost $2 ($10 long).
	 */
	@Test
	void reportMatchesTheOneWorkedOutByHand() {
		open("fifo", 1_000_000, 0);
		open("hifo", 1_000_000, 0);
		lots.chooseMethod("hifo", "HIFO");
		for (String trader : List.of("fifo", "hifo")) {
			onDay(1);
			trade("ana", trader, 200, 10);
			onDay(200);
			trade("ana", trader, 300, 10);
			onDay(400);
			trade(trader, "ben", 400, 15);
			onDay(401);
		}

		assertThat(reports.inSql(2027)).containsEntry("fifo", new Gains(500, 2_000))
			.containsEntry("hifo", new Gains(1_000, 1_000));
		assertThat(reports.inJava(2027)).isEqualTo(reports.inSql(2027));
		assertThat(reports.inSql(2026)).doesNotContainKeys("fifo", "hifo");
		assertThat(lots.openLots("fifo")).containsExactly(new OpenLot("BOBA", FIRST_DAY.plusDays(199), 300, 5));
		assertThat(lots.openLots("hifo")).containsExactly(new OpenLot("BOBA", FIRST_DAY, 200, 5));
	}

	@Test
	void tradeThatNeverSettlesNeverBecomesALot() {
		open("broke", 0, 0);
		trade("ana", "broke", 200, 5);

		for (int day = 2; day <= 6; day++) {
			onDay(day);
		}

		assertThat(lots.openLots("broke")).isEmpty();
		assertThat(count("lot_sales")).isZero();
		assertGoldenRulesHold();
	}

	@Test
	void javaAndSqlReportsAgreeOnRandomTrades() {
		long seed = Long.getLong("snax.seed", System.nanoTime());
		System.out.println("TaxLotsTest seed: " + seed);
		Random random = new Random(seed);
		List<String> traders = List.of("ana", "ben", "cy");
		lots.chooseMethod("ben", "HIFO");
		int day = 1;
		for (int i = 0; i < 100; i++) {
			trade(traders.get(random.nextInt(3)), traders.get(random.nextInt(3)), 150 + random.nextInt(100),
					1 + random.nextInt(60));
			day += random.nextInt(18);
			onDay(day);
		}
		onDay(day + 1);

		for (int year = 2026; year <= FIRST_DAY.plusDays(day).getYear(); year++) {
			assertThat(reports.inJava(year)).as("seed %d, year %d", seed, year).isEqualTo(reports.inSql(year));
		}
		assertThat(reports.inSql(2027).values()).as("seed %d", seed)
			.anyMatch(gains -> gains.longTermInCents() != 0)
			.anyMatch(gains -> gains.shortTermInCents() != 0);
		assertThat(rules.violations()).as("seed %d", seed).isEmpty();
	}

	@Test
	void flipperOnlyHasShortTermGainsAndHoarderOnlyLongTerm() {
		open("flipper", 1_000_000, 0);
		open("hoarder", 1_000_000, 0);
		for (Snack snack : Snack.values()) {
			client.place("ana", "sell " + snack, OrderRequest.limit(snack, Side.SELL, 205, 1_000));
			client.place("ben", "buy " + snack, OrderRequest.limit(snack, Side.BUY, 210, 1_000));
			client.place("cy", "bid " + snack, OrderRequest.limit(snack, Side.BUY, 195, 1_000));
			client.place("ana", "more " + snack, OrderRequest.limit(snack, Side.SELL, 205, 1_000));
		}
		Flipper flipper = new Flipper(new Random(1));
		Hoarder hoarder = new Hoarder(new Random(2));

		for (int day = 1; day < 500; day += 5) {
			onDay(day);
			flipper.act(client);
			hoarder.act(client);
		}
		onDay(502);

		Gains flipped = reports.inSql(2026).get("flipper");
		assertThat(flipped.shortTermInCents()).isNotZero();
		assertThat(reports.inSql(2027).get("flipper").longTermInCents()).isZero();
		assertThat(reports.inSql(2026)).doesNotContainKey("hoarder");
		assertThat(reports.inSql(2027).get("hoarder").longTermInCents()).isNotZero();
		assertThat(reports.inSql(2027).get("hoarder").shortTermInCents()).isZero();
		assertGoldenRulesHold();
	}

	private void trade(String seller, String buyer, long price, long quantity) {
		requests++;
		client.place(seller, "s" + requests, OrderRequest.limit(Snack.BOBA, Side.SELL, price, quantity));
		client.place(buyer, "b" + requests, OrderRequest.limit(Snack.BOBA, Side.BUY, price, quantity));
	}

	/** Day 1 is the first market day. Whatever was traded before this day settles. */
	private void onDay(int day) {
		LocalDate date = FIRST_DAY.plusDays(day - 1);
		waitForMessages();
		jdbc.sql("update market_day set today = :day").param("day", date).update();
		settlement.settleDue();
		waitForMessages();
	}

}
