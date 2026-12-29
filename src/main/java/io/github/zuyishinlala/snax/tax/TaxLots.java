package io.github.zuyishinlala.snax.tax;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.zuyishinlala.snax.exchange.RequestRejectedException;
import io.github.zuyishinlala.snax.exchange.RequestRejectedException.Reason;
import io.github.zuyishinlala.snax.messages.TradeMessage;
import io.github.zuyishinlala.snax.tax.LotMatcher.LotUse;

@Component
public class TaxLots {

	private final JdbcClient jdbc;

	private final Map<String, LotMethod> methods;

	TaxLots(JdbcClient jdbc, List<LotMethod> methods) {
		this.jdbc = jdbc;
		this.methods = methods.stream().collect(Collectors.toMap(LotMethod::name, Function.identity()));
	}

	/**
	 * Uses up the seller's lots and gives the buyer a new one. Does nothing if this trade is already in the lots, so a
	 * repeated message is harmless. The dates are trade dates, not settlement dates.
	 */
	@Transactional
	public void record(TradeMessage trade) {
		boolean firstTime = jdbc.sql("insert into trades_in_lots (trade_id) values (:trade) on conflict do nothing")
			.param("trade", trade.tradeId())
			.update() == 1;
		if (!firstTime) {
			return;
		}
		List<Lot> sellersLots = lockOpenLots(trade.sellerId(), trade.snack());
		for (LotUse use : LotMatcher.sell(sellersLots, trade.quantity(), methodOf(trade.sellerId()))) {
			sell(use, trade);
		}
		addLot(trade.buyerId(), trade.snack(), trade.tradeDay(), trade.priceInCents(), trade.quantity(),
				trade.tradeId());
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void addOpeningLot(long traderId, String snack, LocalDate day, long costInCents, long quantity) {
		addLot(traderId, snack, day, costInCents, quantity, null);
	}

	@Transactional
	public void chooseMethod(String trader, String method) {
		if (!methods.containsKey(method)) {
			throw new RequestRejectedException(Reason.INVALID,
					"Unknown lot method " + method + ". Choose from " + new TreeSet<>(methods.keySet()));
		}
		jdbc.sql("update traders set lot_method = :method where name = :trader")
			.param("method", method)
			.param("trader", trader)
			.update();
	}

	public List<OpenLot> openLots(String trader) {
		return jdbc.sql("""
				select l.snack, l.acquired_on, l.cost_in_cents, l.remaining as quantity
				from tax_lots l join traders t on t.id = l.trader_id
				where t.name = :trader and l.remaining > 0
				order by l.snack, l.acquired_on, l.id
				""").param("trader", trader).query(OpenLot.class).list();
	}

	private LotMethod methodOf(long traderId) {
		String name = jdbc.sql("select lot_method from traders where id = :id")
			.param("id", traderId)
			.query(String.class)
			.single();
		return methods.get(name);
	}

	private List<Lot> lockOpenLots(long traderId, String snack) {
		return jdbc.sql("""
				select id, acquired_on, cost_in_cents, remaining from tax_lots
				where trader_id = :trader and snack = :snack and remaining > 0
				order by id
				for update
				""").param("trader", traderId).param("snack", snack).query(Lot.class).list();
	}

	private void sell(LotUse use, TradeMessage trade) {
		jdbc.sql("update tax_lots set remaining = remaining - :quantity where id = :lot")
			.param("quantity", use.quantity())
			.param("lot", use.lot().id())
			.update();
		jdbc.sql("""
				insert into lot_sales (lot_id, trade_id, sold_on, price_in_cents, quantity)
				values (:lot, :trade, :soldOn, :price, :quantity)
				""")
			.param("lot", use.lot().id())
			.param("trade", trade.tradeId())
			.param("soldOn", trade.tradeDay())
			.param("price", trade.priceInCents())
			.param("quantity", use.quantity())
			.update();
	}

	private void addLot(long traderId, String snack, LocalDate day, long costInCents, long quantity, Long tradeId) {
		jdbc.sql("""
				insert into tax_lots (trader_id, snack, acquired_on, cost_in_cents, quantity, remaining, trade_id)
				values (:trader, :snack, :day, :cost, :quantity, :quantity, :trade)
				""")
			.param("trader", traderId)
			.param("snack", snack)
			.param("day", day)
			.param("cost", costInCents)
			.param("quantity", quantity)
			.param("trade", tradeId)
			.update();
	}

	public record OpenLot(String snack, LocalDate acquiredOn, long costInCents, long quantity) {
	}

}
