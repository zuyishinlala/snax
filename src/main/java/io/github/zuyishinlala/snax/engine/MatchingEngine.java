package io.github.zuyishinlala.snax.engine;

import java.util.List;
import java.util.function.Function;

/** Keeps one order book per snack and makes sure only one thread uses a book at a time. */
public interface MatchingEngine extends AutoCloseable {

	<T> T withBook(Snack snack, Function<OrderBook, T> work);

	default List<Trade> place(Snack snack, Order order) {
		return withBook(snack, book -> book.place(order));
	}

	default List<Trade> place(Snack snack, MarketOrder order) {
		return withBook(snack, book -> book.place(order));
	}

	default boolean cancel(Snack snack, long orderId) {
		return withBook(snack, book -> book.cancel(orderId));
	}

	@Override
	default void close() {
	}

}
