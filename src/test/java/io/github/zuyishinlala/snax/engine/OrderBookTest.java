package io.github.zuyishinlala.snax.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OrderBookTest {

	@Test
	void buyerGetsTheCheapestSharesFirstThenTheEarliest() {
		OrderBook book = new OrderBook();
		Order a = new Order(1, Side.SELL, 210, 5);
		Order b = new Order(2, Side.SELL, 210, 5);
		Order c = new Order(3, Side.SELL, 205, 5);
		Order d = new Order(4, Side.BUY, 210, 12);

		assertThat(book.place(a)).isEmpty();
		assertThat(book.place(b)).isEmpty();
		assertThat(book.place(c)).isEmpty();

		assertThat(book.place(d)).containsExactly(
				new Trade(d.id(), c.id(), 205, 5),
				new Trade(d.id(), a.id(), 210, 5),
				new Trade(d.id(), b.id(), 210, 2));

		assertThat(book.remainingQuantity(b.id())).isEqualTo(3);
	}

}
