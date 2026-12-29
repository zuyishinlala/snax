package io.github.zuyishinlala.snax.messages;

public final class Topics {

	/** Every trade the engine makes. */
	public static final String TRADES = "snax.trades";

	/** Every trade whose cash and shares have moved. */
	public static final String SETTLED_TRADES = "snax.settled-trades";

	private static final String DEAD_LETTER_SUFFIX = "-dlt";

	private Topics() {
	}

	public static String deadLettersOf(String topic) {
		return topic + DEAD_LETTER_SUFFIX;
	}

}
