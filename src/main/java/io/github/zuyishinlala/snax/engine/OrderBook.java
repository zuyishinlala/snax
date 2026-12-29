package io.github.zuyishinlala.snax.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.SequencedSet;
import java.util.TreeMap;

/** Not safe for several threads. Use it through a {@link MatchingEngine}. */
public class OrderBook {

	private static final long LOWEST_PRICE = 1;

	private static final long HIGHEST_PRICE = Long.MAX_VALUE;

	private final TreeMap<Long, SequencedSet<WaitingOrder>> buyers = new TreeMap<>(Comparator.reverseOrder());

	private final TreeMap<Long, SequencedSet<WaitingOrder>> sellers = new TreeMap<>();

	private final Map<Long, WaitingOrder> waitingById = new HashMap<>();

	public List<Trade> place(Order order) {
		requireNotWaiting(order.id());
		List<Trade> trades = match(order.id(), order.side(), order.priceInCents(), order.quantity());
		long remaining = order.quantity() - trades.stream().mapToLong(Trade::quantity).sum();
		if (remaining > 0) {
			add(new WaitingOrder(order.id(), order.side(), order.priceInCents(), remaining));
		}
		return trades;
	}

	/** Fills what it can at any price. Whatever is left never waits in the book. */
	public List<Trade> place(MarketOrder order) {
		requireNotWaiting(order.id());
		long anyPrice = order.side() == Side.BUY ? HIGHEST_PRICE : LOWEST_PRICE;
		return match(order.id(), order.side(), anyPrice, order.quantity());
	}

	/** Returns false if the order isn't waiting, for example because it already filled. */
	public boolean cancel(long orderId) {
		WaitingOrder waiting = waitingById.get(orderId);
		if (waiting == null) {
			return false;
		}
		remove(waiting);
		return true;
	}

	public void clear() {
		buyers.clear();
		sellers.clear();
		waitingById.clear();
	}

	public long remainingQuantity(long orderId) {
		WaitingOrder waiting = waitingById.get(orderId);
		return waiting == null ? 0 : waiting.remaining;
	}

	public OptionalLong bestPrice(Side side) {
		TreeMap<Long, SequencedSet<WaitingOrder>> prices = pricesFor(side);
		return prices.isEmpty() ? OptionalLong.empty() : OptionalLong.of(prices.firstKey());
	}

	private List<Trade> match(long id, Side side, long limit, long wanted) {
		TreeMap<Long, SequencedSet<WaitingOrder>> otherSide = pricesFor(side == Side.BUY ? Side.SELL : Side.BUY);
		List<Trade> trades = new ArrayList<>();
		long remaining = wanted;

		while (remaining > 0 && !otherSide.isEmpty() && accepts(side, limit, otherSide.firstKey())) {
			WaitingOrder waiting = otherSide.firstEntry().getValue().getFirst();
			long quantity = Math.min(remaining, waiting.remaining);
			trades.add(side == Side.BUY
					? new Trade(id, waiting.id, waiting.price, quantity)
					: new Trade(waiting.id, id, waiting.price, quantity));
			remaining -= quantity;
			waiting.remaining -= quantity;
			if (waiting.remaining == 0) {
				remove(waiting);
			}
		}
		return List.copyOf(trades);
	}

	private static boolean accepts(Side side, long limit, long price) {
		return side == Side.BUY ? price <= limit : price >= limit;
	}

	private void requireNotWaiting(long orderId) {
		if (waitingById.containsKey(orderId)) {
			throw new IllegalArgumentException("Order is already in the book: " + orderId);
		}
	}

	private void add(WaitingOrder waiting) {
		pricesFor(waiting.side).computeIfAbsent(waiting.price, price -> new LinkedHashSet<>()).addLast(waiting);
		waitingById.put(waiting.id, waiting);
	}

	private void remove(WaitingOrder waiting) {
		TreeMap<Long, SequencedSet<WaitingOrder>> prices = pricesFor(waiting.side);
		SequencedSet<WaitingOrder> line = prices.get(waiting.price);
		line.remove(waiting);
		if (line.isEmpty()) {
			prices.remove(waiting.price);
		}
		waitingById.remove(waiting.id);
	}

	private TreeMap<Long, SequencedSet<WaitingOrder>> pricesFor(Side side) {
		return side == Side.BUY ? buyers : sellers;
	}

	private static class WaitingOrder {

		private final long id;

		private final Side side;

		private final long price;

		private long remaining;

		private WaitingOrder(long id, Side side, long price, long remaining) {
			this.id = id;
			this.side = side;
			this.price = price;
			this.remaining = remaining;
		}

	}

}
