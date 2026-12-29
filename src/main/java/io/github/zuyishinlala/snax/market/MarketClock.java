package io.github.zuyishinlala.snax.market;

import java.time.LocalDate;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The exchange's own calendar. It lives in the database, so a restart never skips or repeats a day. */
@Component
public class MarketClock {

	private static final int LOCK = 5_731;

	private final JdbcClient jdbc;

	MarketClock(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public LocalDate today() {
		return jdbc.sql("select today from market_day").query(LocalDate.class).single();
	}

	/**
	 * Until this transaction ends, the day can't change. This takes an advisory lock because those queue in order. With "for
	 * share", new orders kept overtaking a day that was waiting to end. The day is read in a second statement, because one
	 * that had to wait for the lock would still see the old day.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public LocalDate holdToday() {
		jdbc.sql("select pg_advisory_xact_lock_shared(:lock)").param("lock", LOCK).query().listOfRows();
		return today();
	}

	@Transactional
	public LocalDate startNextDay() {
		jdbc.sql("select pg_advisory_xact_lock(:lock)").param("lock", LOCK).query().listOfRows();
		return jdbc.sql("update market_day set today = today + 1 returning today").query(LocalDate.class).single();
	}

}
