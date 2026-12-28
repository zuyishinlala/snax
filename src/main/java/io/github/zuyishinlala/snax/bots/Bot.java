package io.github.zuyishinlala.snax.bots;

public interface Bot {

	String name();

	/** One turn. Anything the exchange refuses comes back as a reply, not an exception. */
	void act(ExchangeClient exchange);

}
