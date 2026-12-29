package io.github.zuyishinlala.snax.exchange;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.engine.Trade;
import io.github.zuyishinlala.snax.messages.TradeMessage;

@Repository
class OrderRepository {

	private static final String SELECT_ORDER = """
			select o.id, t.name as trader, o.snack, o.side, o.type, o.limit_price_in_cents, o.quantity, o.remaining,
			       o.status
			from orders o join traders t on t.id = o.trader_id
			""";

	private final JdbcClient jdbc;

	OrderRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	Optional<Long> findTraderId(String name) {
		return jdbc.sql("select id from traders where name = :name").param("name", name).query(Long.class).optional();
	}

	/** Returns nothing if this trader already used the request id. */
	Optional<Long> insert(long traderId, String requestId, OrderRequest request) {
		return jdbc.sql("""
				insert into orders (trader_id, request_id, snack, side, type, limit_price_in_cents, quantity, remaining,
				                    status)
				values (:traderId, :requestId, :snack, :side, :type, :limitPrice, :quantity, :quantity, 'OPEN')
				on conflict (trader_id, request_id) do nothing
				returning id
				""")
			.param("traderId", traderId)
			.param("requestId", requestId)
			.param("snack", request.snack().name())
			.param("side", request.side().name())
			.param("type", request.type().name())
			.param("limitPrice", request.limitPriceInCents())
			.param("quantity", request.quantity())
			.query(Long.class)
			.optional();
	}

	OrderRow get(long orderId) {
		return jdbc.sql(SELECT_ORDER + "where o.id = :id").param("id", orderId).query(OrderRow.class).single();
	}

	OrderRow getByRequestId(long traderId, String requestId) {
		return jdbc.sql(SELECT_ORDER + "where o.trader_id = :traderId and o.request_id = :requestId")
			.param("traderId", traderId)
			.param("requestId", requestId)
			.query(OrderRow.class)
			.single();
	}

	Optional<OrderRow> find(String trader, long orderId) {
		return jdbc.sql(SELECT_ORDER + "where o.id = :id and t.name = :trader")
			.param("id", orderId)
			.param("trader", trader)
			.query(OrderRow.class)
			.optional();
	}

	List<OrderRow> findOpen(Snack snack) {
		return jdbc.sql(SELECT_ORDER + "where o.snack = :snack and o.status = 'OPEN' order by o.id")
			.param("snack", snack.name())
			.query(OrderRow.class)
			.list();
	}

	List<OrderView.Fill> findFills(long orderId) {
		return jdbc.sql("""
				select t.id as trade_id, t.price_in_cents, t.quantity, coalesce(s.status, 'PENDING') as settlement
				from trades t left join settlements s on s.trade_id = t.id
				where t.buy_order_id = :id or t.sell_order_id = :id
				order by t.id
				""").param("id", orderId).query(OrderView.Fill.class).list();
	}

	TradeMessage recordTrade(Snack snack, Trade trade, LocalDate today) {
		TradeMessage message = jdbc.sql("""
				with trade as (
				    insert into trades (snack, buy_order_id, sell_order_id, price_in_cents, quantity, trade_day)
				    values (:snack, :buy, :sell, :price, :quantity, :today)
				    returning *)
				select trade.id as trade_id, trade.snack, buy.trader_id as buyer_id, sell.trader_id as seller_id,
				       trade.price_in_cents, trade.quantity, trade.trade_day
				from trade
				join orders buy on buy.id = trade.buy_order_id
				join orders sell on sell.id = trade.sell_order_id
				""")
			.param("snack", snack.name())
			.param("buy", trade.buyOrderId())
			.param("sell", trade.sellOrderId())
			.param("price", trade.priceInCents())
			.param("quantity", trade.quantity())
			.param("today", today)
			.query(TradeMessage.class)
			.single();
		jdbc.sql("""
				update orders
				set remaining = remaining - :quantity,
				    status    = case when remaining = :quantity then 'FILLED' else status end
				where id in (:buy, :sell)
				""")
			.param("quantity", trade.quantity())
			.param("buy", trade.buyOrderId())
			.param("sell", trade.sellOrderId())
			.update();
		return message;
	}

	void cancel(long orderId) {
		jdbc.sql("update orders set status = 'CANCELLED' where id = :id and status = 'OPEN'")
			.param("id", orderId)
			.update();
	}

	record OrderRow(long id, String trader, Snack snack, Side side, OrderType type, Long limitPriceInCents,
			long quantity, long remaining, OrderStatus status) {

		boolean asksForTheSameAs(OrderRequest request) {
			return new OrderRequest(snack, side, type, limitPriceInCents, quantity).equals(request);
		}

	}

}
