package io.github.zuyishinlala.snax.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The simplest order book that could be right: one list, searched from the start every time. */
class SlowOrderBook {

	private final List<Entry> waiting = new ArrayList<>();

	List<Trade> place(Order order) {
		List<Trade> trades = new ArrayList<>();
		long remaining = match(order.id(), order.side(), order.priceInCents(), order.quantity(), trades);
		if (remaining > 0) {
			waiting.add(new Entry(order.id(), order.side(), order.priceInCents(), remaining));
		}
		return trades;
	}

	List<Trade> place(MarketOrder order) {
		List<Trade> trades = new ArrayList<>();
		match(order.id(), order.side(), order.side() == Side.BUY ? Long.MAX_VALUE : 0, order.quantity(), trades);
		return trades;
	}

	boolean cancel(long id) {
		return waiting.removeIf(entry -> entry.id == id);
	}

	private long match(long id, Side side, long limit, long remaining, List<Trade> trades) {
		Comparator<Entry> cheapest = Comparator.comparingLong(entry -> entry.price);
		while (remaining > 0) {
			Entry best = waiting.stream()
				.filter(entry -> entry.side != side)
				.filter(entry -> side == Side.BUY ? entry.price <= limit : entry.price >= limit)
				.min(side == Side.BUY ? cheapest : cheapest.reversed())
				.orElse(null);
			if (best == null) {
				break;
			}
			long quantity = Math.min(remaining, best.remaining);
			trades.add(side == Side.BUY
					? new Trade(id, best.id, best.price, quantity)
					: new Trade(best.id, id, best.price, quantity));
			remaining -= quantity;
			best.remaining -= quantity;
			waiting.removeIf(entry -> entry.remaining == 0);
		}
		return remaining;
	}

	private static class Entry {

		final long id;

		final Side side;

		final long price;

		long remaining;

		Entry(long id, Side side, long price, long remaining) {
			this.id = id;
			this.side = side;
			this.price = price;
			this.remaining = remaining;
		}

	}

}
