package io.github.zuyishinlala.snax.settlement;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.zuyishinlala.snax.ledger.Ledger;
import io.github.zuyishinlala.snax.ledger.Ledger.Posting;
import io.github.zuyishinlala.snax.market.MarketClock;
import io.github.zuyishinlala.snax.messages.Outbox;
import io.github.zuyishinlala.snax.messages.Topics;
import io.github.zuyishinlala.snax.messages.TradeMessage;

@Service
public class Settlement {

	private static final Logger log = LoggerFactory.getLogger(Settlement.class);

	private static final int RETRY_DAYS = 3;

	private final JdbcClient jdbc;

	private final TransactionTemplate transaction;

	private final MarketClock clock;

	private final Ledger ledger;

	private final Outbox outbox;

	Settlement(JdbcClient jdbc, TransactionTemplate transaction, MarketClock clock, Ledger ledger, Outbox outbox) {
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.clock = clock;
		this.ledger = ledger;
		this.outbox = outbox;
	}

	/**
	 * Does nothing if this trade is already scheduled, so a repeated message is harmless. A trade from the last moments of a
	 * day can arrive after the next day's settlement has started, so one that is already due settles straight away.
	 */
	public void schedule(TradeMessage trade) {
		LocalDate settlesOn = trade.tradeDay().plusDays(1);
		jdbc.sql("""
				insert into settlements (trade_id, snack, buyer_id, seller_id, price_in_cents, quantity, trade_day,
				                         settles_on)
				values (:trade, :snack, :buyer, :seller, :price, :quantity, :day, :nextDay)
				on conflict (trade_id) do nothing
				""")
			.param("trade", trade.tradeId())
			.param("snack", trade.snack())
			.param("buyer", trade.buyerId())
			.param("seller", trade.sellerId())
			.param("price", trade.priceInCents())
			.param("quantity", trade.quantity())
			.param("day", trade.tradeDay())
			.param("nextDay", settlesOn)
			.update();
		LocalDate today = clock.today();
		if (!settlesOn.isAfter(today)) {
			settleAlone(trade.tradeId(), today);
		}
	}

	/** Settles each due trade in its own transaction, so stopping halfway leaves the rest for the next run. */
	public void settleDue() {
		LocalDate today = clock.today();
		List<Long> due = jdbc.sql("""
				select trade_id from settlements
				where status = 'PENDING' and settles_on <= :today
				order by settles_on, trade_id
				""").param("today", today).query(Long.class).list();
		for (long tradeId : due) {
			settleAlone(tradeId, today);
		}
	}

	private void settleAlone(long tradeId, LocalDate today) {
		try {
			transaction.executeWithoutResult(status -> settle(tradeId, today));
		}
		catch (TransactionException | DataAccessResourceFailureException e) {
			throw e;
		}
		catch (RuntimeException e) {
			log.error("Trade {} could not be settled and stays pending", tradeId, e);
		}
	}

	private void settle(long tradeId, LocalDate today) {
		Optional<TradeMessage> locked = lockIfStillDue(tradeId, today);
		if (locked.isEmpty()) {
			return;
		}
		TradeMessage trade = locked.get();
		TradeAccounts accounts = accountsFor(trade);
		long cost = Math.multiplyExact(trade.priceInCents(), trade.quantity());

		Map<Long, Long> balances = ledger.lockAndGetBalances(List.of(accounts.buyerCash(), accounts.sellerShares()));
		if (balances.get(accounts.buyerCash()) < cost || balances.get(accounts.sellerShares()) < trade.quantity()) {
			postpone(tradeId, today);
			return;
		}

		String description = "Trade of %d %s at %d cents".formatted(trade.quantity(), trade.snack(), trade.priceInCents());
		ledger.recordTrade(today, description, tradeId, List.of(
				new Posting(accounts.buyerCash(), -cost),
				new Posting(accounts.sellerCash(), cost),
				new Posting(accounts.sellerShares(), -trade.quantity()),
				new Posting(accounts.buyerShares(), trade.quantity())));
		jdbc.sql("update settlements set status = 'SETTLED' where trade_id = :id").param("id", tradeId).update();
		outbox.add(Topics.SETTLED_TRADES, trade);
	}

	/** Skips a trade that another settlement run is working on or has finished. */
	private Optional<TradeMessage> lockIfStillDue(long tradeId, LocalDate today) {
		return jdbc.sql("""
				select trade_id, snack, buyer_id, seller_id, price_in_cents, quantity, trade_day
				from settlements
				where trade_id = :id and status = 'PENDING' and settles_on <= :today
				for update skip locked
				""").param("id", tradeId).param("today", today).query(TradeMessage.class).optional();
	}

	private TradeAccounts accountsFor(TradeMessage trade) {
		return jdbc.sql("""
				select max(id) filter (where trader_id = :buyer and asset = 'CASH')   as buyer_cash,
				       max(id) filter (where trader_id = :seller and asset = 'CASH')  as seller_cash,
				       max(id) filter (where trader_id = :buyer and asset = :snack)   as buyer_shares,
				       max(id) filter (where trader_id = :seller and asset = :snack)  as seller_shares
				from accounts
				where trader_id in (:buyer, :seller)
				""")
			.param("buyer", trade.buyerId())
			.param("seller", trade.sellerId())
			.param("snack", trade.snack())
			.query(TradeAccounts.class)
			.single();
	}

	private void postpone(long tradeId, LocalDate today) {
		jdbc.sql("""
				update settlements
				set failures   = failures + 1,
				    settles_on = :tomorrow,
				    status     = case when failures >= :retries then 'CANCELLED' else status end
				where trade_id = :id
				""")
			.param("tomorrow", today.plusDays(1))
			.param("retries", RETRY_DAYS)
			.param("id", tradeId)
			.update();
	}

	private record TradeAccounts(long buyerCash, long sellerCash, long buyerShares, long sellerShares) {
	}

}
