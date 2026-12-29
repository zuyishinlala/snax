package io.github.zuyishinlala.snax.rules;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Looks for anything in the database that breaks a golden rule. Each query counts the rows that do. */
@Component
public class GoldenRules {

	private static final Map<String, String> VIOLATIONS = new LinkedHashMap<>();

	static {
		VIOLATIONS.put("Ledger entries that don't balance to zero", """
				select count(*) from (
				    select p.entry_id from postings p join accounts a on a.id = p.account_id
				    group by p.entry_id, a.asset having sum(p.amount) <> 0) unbalanced
				""");
		VIOLATIONS.put("Trades that created or destroyed cash or shares", """
				select count(*) from postings p
				join ledger_entries e on e.id = p.entry_id
				join accounts a on a.id = p.account_id
				where e.trade_id is not null and a.trader_id is null
				""");
		VIOLATIONS.put("Accounts below zero", """
				select count(*) from (
				    select a.id from accounts a join postings p on p.account_id = a.id
				    where a.trader_id is not null
				    group by a.id having sum(p.amount) < 0) overdrawn
				""");
		VIOLATIONS.put("Trades settled without a ledger entry, or the other way round", """
				select count(*) from trades t
				left join settlements s on s.trade_id = t.id
				left join ledger_entries e on e.trade_id = t.id
				where coalesce(s.status = 'SETTLED', false) <> (e.id is not null)
				""");
		VIOLATIONS.put("Trades settled for the wrong amounts or accounts", """
				select count(*) from trades t
				join orders buy on buy.id = t.buy_order_id
				join orders sell on sell.id = t.sell_order_id
				join ledger_entries e on e.trade_id = t.id
				where (select array_agg((a.trader_id, a.asset, p.amount)::text
				                        order by (a.trader_id, a.asset, p.amount)::text)
				       from postings p join accounts a on a.id = p.account_id
				       where p.entry_id = e.id)
				      is distinct from
				      (select array_agg((trader_id, asset, amount)::text order by (trader_id, asset, amount)::text)
				       from (values (buy.trader_id, 'CASH', -t.price_in_cents * t.quantity),
				                    (sell.trader_id, 'CASH', t.price_in_cents * t.quantity),
				                    (sell.trader_id, t.snack, -t.quantity),
				                    (buy.trader_id, t.snack, t.quantity)) should_be (trader_id, asset, amount))
				""");
		VIOLATIONS.put("Tax lots that don't add up to the shares owned", """
				select count(*) from (
				    select a.trader_id, a.asset, sum(p.amount) as shares
				    from accounts a
				    join postings p on p.account_id = a.id
				    join ledger_entries e on e.id = p.entry_id
				    where a.trader_id is not null and a.asset <> 'CASH'
				      and (e.trade_id is null or exists (select 1 from trades_in_lots l where l.trade_id = e.trade_id))
				    group by a.trader_id, a.asset) owned
				full join (
				    select trader_id, snack, sum(remaining) as shares from tax_lots group by trader_id, snack) lots
				on lots.trader_id = owned.trader_id and lots.snack = owned.asset
				where coalesce(owned.shares, 0) <> coalesce(lots.shares, 0)
				""");
		VIOLATIONS.put("Fills at a worse price than the limit", """
				select count(*) from trades t
				join orders buy on buy.id = t.buy_order_id
				join orders sell on sell.id = t.sell_order_id
				where t.price_in_cents > buy.limit_price_in_cents or t.price_in_cents < sell.limit_price_in_cents
				""");
		VIOLATIONS.put("Orders whose fills don't add up", """
				select count(*) from orders o
				left join (
				    select order_id, sum(quantity) as filled
				    from (select buy_order_id as order_id, quantity from trades
				          union all
				          select sell_order_id, quantity from trades) fills
				    group by order_id) f on f.order_id = o.id
				where o.quantity - o.remaining <> coalesce(f.filled, 0)
				""");
		VIOLATIONS.put("Requests that created more than one order", """
				select count(*) from (
				    select 1 from orders group by trader_id, request_id having count(*) > 1) repeated
				""");
	}

	private static final Map<String, String> IN_TRANSIT = new LinkedHashMap<>();

	static {
		IN_TRANSIT.put("Messages waiting in the outbox", "select count(*) from outbox where sent_at is null");
		IN_TRANSIT.put("Trades settlement hasn't heard about", """
				select count(*) from trades t where not exists (select 1 from settlements s where s.trade_id = t.id)
				""");
		IN_TRANSIT.put("Settled trades without tax lots", """
				select count(*) from settlements s
				where s.status = 'SETTLED' and not exists (select 1 from trades_in_lots l where l.trade_id = s.trade_id)
				""");
	}

	private final JdbcClient jdbc;

	GoldenRules(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Problem to number of rows. Empty means every rule holds. */
	public Map<String, Long> violations() {
		return nonZero(VIOLATIONS);
	}

	/** Work that is on its way between two parts of the app. This is normal while bots trade and empties when they stop. */
	public Map<String, Long> inTransit() {
		return nonZero(IN_TRANSIT);
	}

	private Map<String, Long> nonZero(Map<String, String> queries) {
		Map<String, Long> found = new LinkedHashMap<>();
		queries.forEach((name, sql) -> {
			long rows = jdbc.sql(sql).query(Long.class).single();
			if (rows > 0) {
				found.put(name, rows);
			}
		});
		return found;
	}

}
