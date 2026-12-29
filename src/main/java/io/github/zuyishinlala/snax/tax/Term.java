package io.github.zuyishinlala.snax.tax;

import java.time.LocalDate;

public enum Term {

	SHORT, LONG;

	/** Exactly one year is still short-term. */
	public static Term between(LocalDate acquiredOn, LocalDate soldOn) {
		return soldOn.isAfter(acquiredOn.plusYears(1)) ? LONG : SHORT;
	}

}
