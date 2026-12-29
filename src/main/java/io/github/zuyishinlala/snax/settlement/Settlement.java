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
import io.github.zuyishinlala.snax.tax.TaxLots;
import io.github.zuyishinlala.snax.tax.TaxLots.SettledTrade;

@Service
public class Settlement {

	private static final Logger log = LoggerFactory.getLogger(Settlement.class);

	private static final int RETRY_DAYS = 3;

	private final JdbcClient jdbc;

	private final TransactionTemplate transaction;

	private final MarketClock clock;

	private final Ledger ledger;

	private final TaxLots lots;

	Settlement(JdbcClient jdbc, TransactionTemplate transaction, MarketClock clock, Ledger ledger,
			TaxLots lots) {
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.clock = clock;
		this.ledger = ledger;
		this.lots = lots;
	}

	/** Settles each due trade in its own transaction, so stopping halfway leaves the rest for the next run. */
	public void settleDue() {
		LocalDate today = clock.today();
		List<Long> due = jdbc.sql("""
				select id from trades
				where settlement = 'PENDING' and settles_on <= :today
				order by settles_on, id
				""").param("today", today).query(Long.class).list();
		for (long tradeId : due) {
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
	}

	private void settle(long tradeId, LocalDate today) {
		Optional<DueTrade> locked = lockIfStillDue(tradeId, today);
		if (locked.isEmpty()) {
			return;
		}
		DueTrade trade = locked.get();
		long cost = Math.multiplyExact(trade.priceInCents(), trade.quantity());

		Map<Long, Long> balances = ledger.lockAndGetBalances(List.of(trade.buyerCash(), trade.sellerShares()));
		if (balances.get(trade.buyerCash()) < cost || balances.get(trade.sellerShares()) < trade.quantity()) {
			postpone(tradeId, today);
			return;
		}

		ledger.recordTrade(today, trade.describe(), tradeId, List.of(
				new Posting(trade.buyerCash(), -cost),
				new Posting(trade.sellerCash(), cost),
				new Posting(trade.sellerShares(), -trade.quantity()),
				new Posting(trade.buyerShares(), trade.quantity())));
		lots.record(new SettledTrade(tradeId, trade.snack(), trade.buyerId(), trade.sellerId(), trade.priceInCents(),
				trade.quantity(), trade.tradeDay()));
		jdbc.sql("update trades set settlement = 'SETTLED' where id = :id").param("id", tradeId).update();
	}

	/** Skips a trade that another settlement run is working on or has finished. */
	private Optional<DueTrade> lockIfStillDue(long tradeId, LocalDate today) {
		boolean mine = jdbc.sql("""
				select id from trades
				where id = :id and settlement = 'PENDING' and settles_on <= :today
				for update skip locked
				""").param("id", tradeId).param("today", today).query(Long.class).optional().isPresent();
		if (!mine) {
			return Optional.empty();
		}
		return Optional.of(jdbc.sql("""
				select t.snack, t.price_in_cents, t.quantity, t.trade_day,
				       buy.trader_id as buyer_id, sell.trader_id as seller_id,
				       buyer_cash.id as buyer_cash, seller_cash.id as seller_cash,
				       buyer_shares.id as buyer_shares, seller_shares.id as seller_shares
				from trades t
				join orders buy on buy.id = t.buy_order_id
				join orders sell on sell.id = t.sell_order_id
				join accounts buyer_cash on buyer_cash.trader_id = buy.trader_id and buyer_cash.asset = 'CASH'
				join accounts seller_cash on seller_cash.trader_id = sell.trader_id and seller_cash.asset = 'CASH'
				join accounts buyer_shares on buyer_shares.trader_id = buy.trader_id and buyer_shares.asset = t.snack
				join accounts seller_shares on seller_shares.trader_id = sell.trader_id and seller_shares.asset = t.snack
				where t.id = :id
				""").param("id", tradeId).query(DueTrade.class).single());
	}

	private void postpone(long tradeId, LocalDate today) {
		jdbc.sql("""
				update trades
				set settlement_failures = settlement_failures + 1,
				    settles_on          = :tomorrow,
				    settlement          = case when settlement_failures >= :retries then 'CANCELLED' else settlement end
				where id = :id
				""")
			.param("tomorrow", today.plusDays(1))
			.param("retries", RETRY_DAYS)
			.param("id", tradeId)
			.update();
	}

	private record DueTrade(String snack, long priceInCents, long quantity, LocalDate tradeDay, long buyerId,
			long sellerId, long buyerCash, long sellerCash, long buyerShares, long sellerShares) {

		String describe() {
			return "Trade of %d %s at %d cents".formatted(quantity, snack, priceInCents);
		}

	}

}
