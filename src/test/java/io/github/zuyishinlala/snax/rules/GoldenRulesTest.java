package io.github.zuyishinlala.snax.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;
import io.github.zuyishinlala.snax.market.MarketClock;
import io.github.zuyishinlala.snax.settlement.Settlement;

/** Damages one settled trade in every way the rules should notice. Each time, the damage is rolled back. */
class GoldenRulesTest extends IntegrationTest {

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	MarketClock clock;

	@Autowired
	Settlement settlement;

	@BeforeEach
	void settleOneTrade() {
		client.place("ana", "s", OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5));
		client.place("ben", "b", OrderRequest.limit(Snack.BOBA, Side.BUY, 205, 5));
		waitForMessages();
		clock.startNextDay();
		settlement.settleDue();
		waitForMessages();
	}

	@ParameterizedTest(name = "{0}: {1}")
	@MethodSource("damage")
	void damageTurnsTheLightRed(String rule, String what, String sql) {
		transaction.executeWithoutResult(status -> {
			status.setRollbackOnly();
			assertThat(rules.violations()).isEmpty();
			jdbc.sql("set local session_replication_role = replica").update();

			for (String statement : sql.split(";")) {
				jdbc.sql(statement).update();
			}

			assertThat(rules.violations()).containsKey(rule);
		});
		assertGoldenRulesHold();
	}

	static Stream<Arguments> damage() {
		return Stream.of(
				Arguments.of("Ledger entries that don't balance to zero", "one posting is a cent off", """
						update postings set amount = amount + 1 where id = (select max(id) from postings)
						"""),
				Arguments.of("Trades that created or destroyed cash or shares", "the exchange pays for the buyer", """
						update postings set account_id = (select id from accounts where trader_id is null and asset = 'CASH')
						where amount = -1025
						"""),
				Arguments.of("Accounts below zero", "a trader's cash is taken twice over", """
						insert into ledger_entries (market_day, description) values (date '2026-01-02', 'damage');
						insert into postings (entry_id, account_id, amount)
						select (select max(id) from ledger_entries), a.id, case when a.trader_id is null then 2000000 else -2000000 end
						from accounts a left join traders t on t.id = a.trader_id
						where a.asset = 'CASH' and (t.name = 'ana' or a.trader_id is null)
						"""),
				Arguments.of("Trades settled without a ledger entry, or the other way round", "a settled trade is pending again",
						"update settlements set status = 'PENDING'"),
				Arguments.of("Trades settled for the wrong amounts or accounts", "a cent less on both sides", """
						update postings set amount = amount - sign(amount) where abs(amount) = 1025
						"""),
				Arguments.of("Trades settled for the wrong amounts or accounts", "the seller pays the buyer", """
						update postings set amount = -amount where abs(amount) = 1025
						"""),
				Arguments.of("Trades settled for the wrong amounts or accounts", "someone else gets the shares", """
						update postings set account_id = (select a.id from accounts a join traders t on t.id = a.trader_id
						                                  where t.name = 'cy' and a.asset = 'BOBA')
						where amount = 5
						"""),
				Arguments.of("Tax lots that don't add up to the shares owned", "a share is missing from the newest lot", """
						update tax_lots set remaining = remaining - 1 where id = (select max(id) from tax_lots)
						"""),
				Arguments.of("Fills at a worse price than the limit", "the buyer's limit was lower", """
						update orders set limit_price_in_cents = 204 where side = 'BUY'
						"""),
				Arguments.of("Orders whose fills don't add up", "a filled order still wants a share", """
						update orders set remaining = 1, status = 'OPEN' where side = 'BUY'
						"""),
				Arguments.of("Requests that created more than one order", "two orders share a request", """
						alter table orders drop constraint orders_trader_id_request_id_key;
						update orders set request_id = 'same', trader_id = (select id from traders where name = 'ana')
						"""));
	}

}
