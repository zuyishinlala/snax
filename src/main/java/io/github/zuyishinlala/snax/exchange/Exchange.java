package io.github.zuyishinlala.snax.exchange;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.zuyishinlala.snax.engine.MarketOrder;
import io.github.zuyishinlala.snax.engine.MatchingEngine;
import io.github.zuyishinlala.snax.engine.Order;
import io.github.zuyishinlala.snax.engine.OrderBook;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.engine.Trade;
import io.github.zuyishinlala.snax.exchange.OrderRepository.OrderRow;
import io.github.zuyishinlala.snax.exchange.RequestRejectedException.Reason;
import io.github.zuyishinlala.snax.market.MarketClock;
import io.github.zuyishinlala.snax.messages.Outbox;
import io.github.zuyishinlala.snax.messages.Topics;

@Service
public class Exchange {

	private final MatchingEngine engine;

	private final OrderRepository orders;

	private final TransactionTemplate transaction;

	private final MarketClock clock;

	private final Outbox outbox;

	private final Set<Snack> booksInStep = ConcurrentHashMap.newKeySet();

	Exchange(MatchingEngine engine, OrderRepository orders, TransactionTemplate transaction, MarketClock clock,
			Outbox outbox) {
		this.engine = engine;
		this.orders = orders;
		this.transaction = transaction;
		this.clock = clock;
		this.outbox = outbox;
	}

	public PlacedOrder place(String trader, String requestId, OrderRequest request) {
		if ((request.type() == OrderType.LIMIT) != (request.limitPriceInCents() != null)) {
			throw new RequestRejectedException(Reason.INVALID,
					"A limit order needs limitPriceInCents, and a market order must leave it out");
		}
		long traderId = orders.findTraderId(trader)
			.orElseThrow(() -> new RequestRejectedException(Reason.NOT_FOUND, "No trader called " + trader));

		return withBook(request.snack(), book -> {
			Optional<Long> newId = orders.insert(traderId, requestId, request);
			if (newId.isEmpty()) {
				OrderRow earlier = orders.getByRequestId(traderId, requestId);
				if (!earlier.asksForTheSameAs(request)) {
					throw new RequestRejectedException(Reason.CONFLICT,
							"This Idempotency-Key was already used for a different order");
				}
				return new PlacedOrder(view(earlier), false);
			}
			long id = newId.get();
			LocalDate today = clock.holdToday();
			for (Trade trade : match(book, id, request)) {
				outbox.add(Topics.TRADES, orders.recordTrade(request.snack(), trade, today));
			}
			if (request.type() == OrderType.MARKET) {
				orders.cancel(id);
			}
			return new PlacedOrder(view(orders.get(id)), true);
		});
	}

	public OrderView cancel(String trader, long orderId) {
		Snack snack = find(trader, orderId).snack();
		return withBook(snack, book -> {
			OrderRow order = find(trader, orderId);
			if (order.status() == OrderStatus.FILLED) {
				throw new RequestRejectedException(Reason.CONFLICT, "Order " + orderId + " has already filled");
			}
			book.cancel(orderId);
			orders.cancel(orderId);
			return view(orders.get(orderId));
		});
	}

	public OrderView get(String trader, long orderId) {
		return view(find(trader, orderId));
	}

	/** The next request for each snack rebuilds its book from the database. */
	public void reloadBooks() {
		booksInStep.clear();
	}

	/**
	 * The transaction runs inside the book's lock, not around it. If the lock were released before the commit, the next
	 * order could trade with one the database doesn't have yet.
	 */
	private <T> T withBook(Snack snack, Function<OrderBook, T> work) {
		return engine.withBook(snack, book -> {
			if (!booksInStep.contains(snack)) {
				reload(snack, book);
				booksInStep.add(snack);
			}
			try {
				return transaction.execute(status -> work.apply(book));
			}
			catch (RequestRejectedException e) {
				throw e;
			}
			catch (RuntimeException | Error e) {
				booksInStep.remove(snack);
				throw e;
			}
		});
	}

	private void reload(Snack snack, OrderBook book) {
		book.clear();
		for (OrderRow open : orders.findOpen(snack)) {
			book.place(new Order(open.id(), open.side(), open.limitPriceInCents(), open.remaining()));
		}
	}

	private static List<Trade> match(OrderBook book, long id, OrderRequest request) {
		return switch (request.type()) {
			case LIMIT -> book.place(new Order(id, request.side(), request.limitPriceInCents(), request.quantity()));
			case MARKET -> book.place(new MarketOrder(id, request.side(), request.quantity()));
		};
	}

	private OrderRow find(String trader, long orderId) {
		return orders.find(trader, orderId)
			.orElseThrow(() -> new RequestRejectedException(Reason.NOT_FOUND, "No order " + orderId + " for " + trader));
	}

	private OrderView view(OrderRow order) {
		return new OrderView(order.id(), order.trader(), order.snack(), order.side(), order.type(),
				order.limitPriceInCents(), order.quantity(), order.remaining(), order.status(),
				orders.findFills(order.id()));
	}

	/** {@code created} is false when this repeats an earlier request. */
	public record PlacedOrder(OrderView order, boolean created) {
	}

}
