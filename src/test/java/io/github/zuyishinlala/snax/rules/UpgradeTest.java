package io.github.zuyishinlala.snax.rules;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import io.github.zuyishinlala.snax.IntegrationTest;

class UpgradeTest extends IntegrationTest {

	@Autowired
	PostgreSQLContainer postgres;

	@Test
	void databaseFromBeforeTaxLotsAndKafkaStillAddsUp() {
		jdbc.sql("create database old").update();
		DataSource database = new DriverManagerDataSource(
				postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/old"), postgres.getUsername(),
				postgres.getPassword());
		JdbcClient old = JdbcClient.create(database);
		migrate(database, "2");
		oneSettledTradeAndOnePending(old);

		migrate(database, "latest");

		GoldenRules oldRules = new GoldenRules(old);
		assertThat(oldRules.violations()).isEmpty();
		assertThat(oldRules.inTransit()).isEmpty();
		assertThat(old.sql("select status from settlements order by trade_id").query(String.class).list())
			.containsExactly("SETTLED", "PENDING");
	}

	private static void migrate(DataSource database, String version) {
		Flyway.configure().dataSource(database).target(version).load().migrate();
	}

	private static void oneSettledTradeAndOnePending(JdbcClient old) {
		old.sql("insert into traders (name) values ('ana'), ('ben')").update();
		old.sql("""
				insert into accounts (trader_id, asset)
				select id, unnest(array['CASH', 'BOBA']) from traders where name in ('ana', 'ben')
				""").update();
		old.sql("""
				insert into orders (trader_id, request_id, snack, side, type, limit_price_in_cents, quantity, remaining, status)
				select id, 'old', 'BOBA', case name when 'ana' then 'SELL' else 'BUY' end, 'LIMIT', 100, 6, 0, 'FILLED'
				from traders where name in ('ana', 'ben')
				""").update();
		old.sql("""
				insert into trades (snack, buy_order_id, sell_order_id, price_in_cents, quantity, trade_day, settles_on, settlement)
				select 'BOBA', buy.id, sell.id, 100, new.quantity, date '2026-01-01', date '2026-01-02', new.settlement
				from orders buy, orders sell, (values (5, 'SETTLED'), (1, 'PENDING')) as new (quantity, settlement)
				where buy.side = 'BUY' and sell.side = 'SELL'
				""").update();
		old.sql("insert into ledger_entries (market_day, description) values ('2026-01-01', 'Opening balances')").update();
		old.sql("""
				insert into ledger_entries (market_day, description, trade_id)
				select date '2026-01-02', 'Trade', id from trades where settlement = 'SETTLED'
				""").update();
		old.sql("""
				insert into postings (entry_id, account_id, amount)
				select e.id, a.id, new.amount
				from (values ('Opening balances', null, 'CASH', -1000), ('Opening balances', 'ben', 'CASH', 1000),
				             ('Opening balances', null, 'BOBA', -10), ('Opening balances', 'ana', 'BOBA', 10),
				             ('Trade', 'ben', 'CASH', -500), ('Trade', 'ana', 'CASH', 500),
				             ('Trade', 'ana', 'BOBA', -5), ('Trade', 'ben', 'BOBA', 5)) as new (entry, trader, asset, amount)
				join ledger_entries e on e.description = new.entry
				left join traders t on t.name = new.trader
				join accounts a on a.asset = new.asset and a.trader_id is not distinct from t.id
				""").update();
	}

}
