package io.github.zuyishinlala.snax.tax;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.zuyishinlala.snax.tax.LotMatcher.LotUse;

@Component
public class TaxLots {

	private final JdbcClient jdbc;

	private final Map<String, LotMethod> methods;

	TaxLots(JdbcClient jdbc, List<LotMethod> methods) {
		this.jdbc = jdbc;
		this.methods = methods.stream().collect(Collectors.toMap(LotMethod::name, Function.identity()));
	}

	/** Uses up the seller's lots, then gives the buyer a new one. The dates are trade dates, not settlement dates. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(SettledTrade trade) {
		for (LotUse use : LotMatcher.sell(lockOpenLots(trade.sellerId(), trade.snack()), trade.quantity(),
				methodOf(trade.sellerId()))) {
			sell(use, trade);
		}
		addLot(trade.buyerId(), trade.snack(), trade.tradeDay(), trade.priceInCents(), trade.quantity(), trade.id());
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void addOpeningLot(long traderId, String snack, LocalDate day, long costInCents, long quantity) {
		addLot(traderId, snack, day, costInCents, quantity, null);
	}

	@Transactional
	public void chooseMethod(String trader, String method) {
		if (!methods.containsKey(method)) {
			throw new IllegalArgumentException("Unknown lot method " + method + ". Choose from " + methods.keySet());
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

	private void sell(LotUse use, SettledTrade trade) {
		jdbc.sql("update tax_lots set remaining = remaining - :quantity where id = :lot")
			.param("quantity", use.quantity())
			.param("lot", use.lot().id())
			.update();
		jdbc.sql("""
				insert into lot_sales (lot_id, trade_id, sold_on, price_in_cents, quantity)
				values (:lot, :trade, :soldOn, :price, :quantity)
				""")
			.param("lot", use.lot().id())
			.param("trade", trade.id())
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

	public record SettledTrade(long id, String snack, long buyerId, long sellerId, long priceInCents, long quantity,
			LocalDate tradeDay) {
	}

	public record OpenLot(String snack, LocalDate acquiredOn, long costInCents, long quantity) {
	}

}
