package io.github.zuyishinlala.snax.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class OrderBook {

	private final TreeMap<Long, Deque<WaitingOrder>> buyers = new TreeMap<>(Comparator.reverseOrder());

	private final TreeMap<Long, Deque<WaitingOrder>> sellers = new TreeMap<>();

	private final Map<Long, WaitingOrder> waitingById = new HashMap<>();

	public List<Trade> place(Order order) {
		if (waitingById.containsKey(order.id())) {
			throw new IllegalArgumentException("Order is already in the book: " + order.id());
		}

		TreeMap<Long, Deque<WaitingOrder>> otherSide = order.side() == Side.BUY ? sellers : buyers;
		List<Trade> trades = new ArrayList<>();
		long remaining = order.quantity();

		while (remaining > 0 && !otherSide.isEmpty() && accepts(order, otherSide.firstKey())) {
			long price = otherSide.firstKey();
			Deque<WaitingOrder> line = otherSide.get(price);
			WaitingOrder waiting = line.getFirst();

			long quantity = Math.min(remaining, waiting.remaining);
			trades.add(trade(order, waiting, price, quantity));
			remaining -= quantity;
			waiting.remaining -= quantity;

			if (waiting.remaining == 0) {
				line.removeFirst();
				waitingById.remove(waiting.id);
				if (line.isEmpty()) {
					otherSide.remove(price);
				}
			}
		}

		if (remaining > 0) {
			addToBook(order, remaining);
		}
		return List.copyOf(trades);
	}

	public long remainingQuantity(long orderId) {
		WaitingOrder waiting = waitingById.get(orderId);
		return waiting == null ? 0 : waiting.remaining;
	}

	private static boolean accepts(Order order, long price) {
		return order.side() == Side.BUY ? price <= order.priceInCents() : price >= order.priceInCents();
	}

	private static Trade trade(Order arriving, WaitingOrder waiting, long price, long quantity) {
		return arriving.side() == Side.BUY
				? new Trade(arriving.id(), waiting.id, price, quantity)
				: new Trade(waiting.id, arriving.id(), price, quantity);
	}

	private void addToBook(Order order, long remaining) {
		WaitingOrder waiting = new WaitingOrder(order.id(), remaining);
		TreeMap<Long, Deque<WaitingOrder>> ownSide = order.side() == Side.BUY ? buyers : sellers;
		ownSide.computeIfAbsent(order.priceInCents(), price -> new ArrayDeque<>()).addLast(waiting);
		waitingById.put(order.id(), waiting);
	}

	private static class WaitingOrder {

		private final long id;

		private long remaining;

		private WaitingOrder(long id, long remaining) {
			this.id = id;
			this.remaining = remaining;
		}

	}

}
