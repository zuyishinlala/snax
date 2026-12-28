package io.github.zuyishinlala.snax.ledger;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.market.MarketClock;

/**
 * Double-entry bookkeeping. Every entry moves amounts between accounts and adds up to zero for each asset, which the
 * database checks when the transaction commits. A balance is the sum of an account's postings.
 */
@Component
public class Ledger {

	public static final String CASH = "CASH";

	private final JdbcClient jdbc;

	private final JdbcTemplate batch;

	private final MarketClock clock;

	Ledger(JdbcClient jdbc, JdbcTemplate batch, MarketClock clock) {
		this.jdbc = jdbc;
		this.batch = batch;
		this.clock = clock;
	}

	/** Returns the trader's id. */
	@Transactional
	public long openAccounts(String trader, long cashInCents, long sharesOfEachSnack) {
		long traderId = jdbc.sql("select id from traders where name = :name")
			.param("name", trader)
			.query(Long.class)
			.single();
		long entryId = addEntry(clock.today(), "Opening balance for " + trader, null);
		open(entryId, traderId, CASH, cashInCents);
		for (Snack snack : Snack.values()) {
			open(entryId, traderId, snack.name(), sharesOfEachSnack);
		}
		return traderId;
	}

	private void open(long entryId, long traderId, String asset, long amount) {
		long account = jdbc.sql("insert into accounts (trader_id, asset) values (:trader, :asset) returning id")
			.param("trader", traderId)
			.param("asset", asset)
			.query(Long.class)
			.single();
		if (amount != 0) {
			long issuer = jdbc.sql("select id from accounts where trader_id is null and asset = :asset")
				.param("asset", asset)
				.query(Long.class)
				.single();
			post(entryId, List.of(new Posting(account, amount), new Posting(issuer, -amount)));
		}
	}

	/** Must run in the caller's transaction, together with whatever the entry records. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordTrade(LocalDate day, String description, long tradeId, List<Posting> postings) {
		post(addEntry(day, description, tradeId), postings);
	}

	/**
	 * Locks the accounts and returns their balances. The ids are locked in order, so two transactions can't each hold one
	 * and wait for the other. A plain "for update" would also block other transactions from adding postings to these
	 * accounts, because of the foreign key, and that can deadlock too.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Map<Long, Long> lockAndGetBalances(List<Long> accountIds) {
		jdbc.sql("select id from accounts where id in (:ids) order by id for no key update")
			.param("ids", accountIds)
			.query(Long.class)
			.list();
		Map<Long, Long> balances = new HashMap<>();
		jdbc.sql("""
				select a.id, coalesce(sum(p.amount), 0)::bigint as balance
				from accounts a left join postings p on p.account_id = a.id
				where a.id in (:ids)
				group by a.id
				""")
			.param("ids", accountIds)
			.query((row, number) -> balances.put(row.getLong("id"), row.getLong("balance")))
			.list();
		return balances;
	}

	/** Cash in cents and shares of each snack, by asset name. Empty if the trader has no accounts. */
	public Map<String, Long> balances(String trader) {
		Map<String, Long> balances = new TreeMap<>();
		jdbc.sql("""
				select a.asset, coalesce(sum(p.amount), 0)::bigint as balance
				from accounts a
				join traders t on t.id = a.trader_id
				left join postings p on p.account_id = a.id
				where t.name = :trader
				group by a.asset
				""")
			.param("trader", trader)
			.query((row, number) -> balances.put(row.getString("asset"), row.getLong("balance")))
			.list();
		return balances;
	}

	private long addEntry(LocalDate day, String description, Long tradeId) {
		return jdbc.sql("""
				insert into ledger_entries (market_day, description, trade_id)
				values (:day, :description, :tradeId)
				returning id
				""")
			.param("day", day)
			.param("description", description)
			.param("tradeId", tradeId)
			.query(Long.class)
			.single();
	}

	private void post(long entryId, List<Posting> postings) {
		batch.batchUpdate("insert into postings (entry_id, account_id, amount) values (?, ?, ?)",
				postings.stream()
					.map(posting -> new Object[] { entryId, posting.accountId(), posting.amount() })
					.toList());
	}

	public record Posting(long accountId, long amount) {
	}

}
