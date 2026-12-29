package io.github.zuyishinlala.snax.tax;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.zuyishinlala.snax.tax.LotMatcher.LotUse;

class LotMatcherTest {

	private static final LocalDate DAY_1 = LocalDate.of(2026, 1, 1);

	private static final Lot CHEAP_AND_OLD = new Lot(1, DAY_1, 200, 10);

	private static final Lot DEAR_AND_NEW = new Lot(2, DAY_1.plusDays(199), 300, 10);

	private static final List<Lot> LOTS = List.of(DEAR_AND_NEW, CHEAP_AND_OLD);

	@Test
	void fifoUsesTheOldestLotFirst() {
		assertThat(LotMatcher.sell(LOTS, 15, new OldestFirst()))
			.containsExactly(new LotUse(CHEAP_AND_OLD, 10), new LotUse(DEAR_AND_NEW, 5));
	}

	@Test
	void hifoUsesTheHighestCostFirst() {
		assertThat(LotMatcher.sell(LOTS, 15, new HighestCostFirst()))
			.containsExactly(new LotUse(DEAR_AND_NEW, 10), new LotUse(CHEAP_AND_OLD, 5));
	}

	@Test
	void sellingExactlyOneLotLeavesTheOthersAlone() {
		assertThat(LotMatcher.sell(LOTS, 10, new OldestFirst())).containsExactly(new LotUse(CHEAP_AND_OLD, 10));
	}

	@Test
	void cannotSellMoreThanTheLotsHold() {
		assertThatIllegalArgumentException().isThrownBy(() -> LotMatcher.sell(LOTS, 21, new OldestFirst()))
			.withMessageContaining("1 shares short");
	}

	@ParameterizedTest
	@CsvSource({
			"2026-01-01, 2026-01-01, SHORT",
			"2026-01-01, 2027-01-01, SHORT",
			"2026-01-01, 2027-01-02, LONG",
			"2028-02-29, 2029-02-28, SHORT",
			"2028-02-29, 2029-03-01, LONG",
			"2026-05-10, 2026-05-01, SHORT" })
	void longTermMeansHeldForMoreThanOneYear(LocalDate acquired, LocalDate sold, Term expected) {
		assertThat(Term.between(acquired, sold)).isEqualTo(expected);
	}

}
