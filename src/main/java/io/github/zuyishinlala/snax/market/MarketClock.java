package io.github.zuyishinlala.snax.market;

import java.time.LocalDate;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The exchange's own calendar. It lives in the database, so a restart never skips or repeats a day. */
@Component
public class MarketClock {

	private final JdbcClient jdbc;

	MarketClock(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public LocalDate today() {
		return jdbc.sql("select today from market_day").query(LocalDate.class).single();
	}

	/** Until this transaction ends, the day can't change. */
	public LocalDate holdToday() {
		return jdbc.sql("select today from market_day for share").query(LocalDate.class).single();
	}

	public LocalDate startNextDay() {
		return jdbc.sql("update market_day set today = today + 1 returning today").query(LocalDate.class).single();
	}

}
