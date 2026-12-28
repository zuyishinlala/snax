package io.github.zuyishinlala.snax.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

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

	@Test
	void sellerGetsTheHighestBidFirstThenTheEarliest() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.BUY, 200, 5));
		book.place(new Order(2, Side.BUY, 200, 5));
		book.place(new Order(3, Side.BUY, 210, 5));

		assertThat(book.place(new Order(4, Side.SELL, 200, 12))).containsExactly(
				new Trade(3, 4, 210, 5),
				new Trade(1, 4, 200, 5),
				new Trade(2, 4, 200, 2));
		assertThat(book.remainingQuantity(2)).isEqualTo(3);
	}

	@Test
	void ordersWaitWhenTheirPricesDoNotMeet() {
		OrderBook book = new OrderBook();

		assertThat(book.place(new Order(1, Side.SELL, 210, 5))).isEmpty();
		assertThat(book.place(new Order(2, Side.BUY, 209, 5))).isEmpty();

		assertThat(book.remainingQuantity(1)).isEqualTo(5);
		assertThat(book.remainingQuantity(2)).isEqualTo(5);
	}

	@Test
	void unfilledPartOfANewOrderWaitsForTheNextSeller() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.SELL, 205, 5));

		assertThat(book.place(new Order(2, Side.BUY, 210, 12))).containsExactly(new Trade(2, 1, 205, 5));
		assertThat(book.remainingQuantity(1)).isZero();
		assertThat(book.remainingQuantity(2)).isEqualTo(7);

		assertThat(book.place(new Order(3, Side.SELL, 200, 7))).containsExactly(new Trade(2, 3, 210, 7));
		assertThat(book.remainingQuantity(2)).isZero();
	}

	@Test
	void partlyFilledOrderKeepsItsPlaceInLine() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.SELL, 210, 5));
		book.place(new Order(2, Side.SELL, 210, 5));
		book.place(new Order(3, Side.BUY, 210, 2));

		assertThat(book.place(new Order(4, Side.BUY, 210, 4))).containsExactly(
				new Trade(4, 1, 210, 3),
				new Trade(4, 2, 210, 1));
	}

	@Test
	void rejectsAnOrderThatIsAlreadyWaiting() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.SELL, 210, 5));

		assertThatIllegalArgumentException().isThrownBy(() -> book.place(new Order(1, Side.SELL, 210, 5)));
		assertThat(book.remainingQuantity(1)).isEqualTo(5);
	}

	@Test
	void rejectsPricesAndQuantitiesThatAreNotPositive() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Order(1, Side.BUY, 0, 5));
		assertThatIllegalArgumentException().isThrownBy(() -> new Order(1, Side.BUY, 210, 0));
		assertThatIllegalArgumentException().isThrownBy(() -> new Order(1, Side.BUY, 210, -5));
	}

	@Test
	void marketOrderTakesTheBestPricesAndDropsWhatItCannotFill() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.SELL, 900, 5));
		book.place(new Order(2, Side.SELL, 205, 5));

		assertThat(book.place(new MarketOrder(3, Side.BUY, 12))).containsExactly(
				new Trade(3, 2, 205, 5),
				new Trade(3, 1, 900, 5));
		assertThat(book.remainingQuantity(3)).isZero();
		assertThat(book.bestPrice(Side.BUY)).isEmpty();
	}

	@Test
	void marketSellTakesTheHighestBidFirst() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.BUY, 1, 5));
		book.place(new Order(2, Side.BUY, 205, 5));

		assertThat(book.place(new MarketOrder(3, Side.SELL, 6))).containsExactly(
				new Trade(2, 3, 205, 5),
				new Trade(1, 3, 1, 1));
	}

	@Test
	void cancelledOrderNeverTrades() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.SELL, 210, 5));
		book.place(new Order(2, Side.SELL, 210, 5));

		assertThat(book.cancel(1)).isTrue();

		assertThat(book.remainingQuantity(1)).isZero();
		assertThat(book.place(new Order(3, Side.BUY, 210, 5))).containsExactly(new Trade(3, 2, 210, 5));
	}

	@Test
	void cancellingTheLastOrderAtAPriceRemovesThatPrice() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.SELL, 205, 5));
		book.place(new Order(2, Side.SELL, 210, 5));

		book.cancel(1);

		assertThat(book.bestPrice(Side.SELL)).hasValue(210);
	}

	@Test
	void cannotCancelAnOrderThatFilledOrNeverExisted() {
		OrderBook book = new OrderBook();
		book.place(new Order(1, Side.SELL, 210, 5));
		book.place(new Order(2, Side.BUY, 210, 5));

		assertThat(book.cancel(1)).isFalse();
		assertThat(book.cancel(99)).isFalse();
	}

}
