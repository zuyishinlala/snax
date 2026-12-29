package io.github.zuyishinlala.snax;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.zuyishinlala.snax.bots.ExchangeClient;
import io.github.zuyishinlala.snax.exchange.Exchange;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTest {

	@Autowired
	protected JdbcClient jdbc;

	@Autowired
	protected Exchange exchange;

	protected ExchangeClient client;

	protected String url;

	@BeforeEach
	void startEmpty(@LocalServerPort int port) {
		url = "http://localhost:" + port;
		client = new ExchangeClient(url);
		jdbc.sql("truncate orders, trades restart identity cascade").update();
		jdbc.sql("insert into traders (name) values ('ana'), ('ben'), ('cy') on conflict do nothing").update();
		exchange.reloadBooks();
	}

	protected long count(String fromAndWhere) {
		return jdbc.sql("select count(*) from " + fromAndWhere).query(Long.class).single();
	}

	protected void assertOrdersAndTradesAgree() {
		assertThat(count("""
				orders o
				where o.quantity - o.remaining <> (
				    select coalesce(sum(t.quantity), 0) from trades t where o.id in (t.buy_order_id, t.sell_order_id))
				""")).as("orders whose fills don't add up").isZero();
		assertThat(count("""
				trades t
				join orders buy on buy.id = t.buy_order_id
				join orders sell on sell.id = t.sell_order_id
				where t.price_in_cents > buy.limit_price_in_cents or t.price_in_cents < sell.limit_price_in_cents
				   or buy.side <> 'BUY' or sell.side <> 'SELL' or buy.snack <> t.snack or sell.snack <> t.snack
				""")).as("trades that break a limit").isZero();
		assertThat(count("orders where type = 'MARKET' and status = 'OPEN'")).as("waiting market orders").isZero();
	}

}
