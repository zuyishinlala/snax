package io.github.zuyishinlala.snax.bots;

import java.util.List;
import java.util.Random;

/** Sends broken orders. Every one of them should be refused. */
public class Butterfingers implements Bot {

	static final List<String> BROKEN_ORDERS = List.of(
			"",
			"{",
			"null",
			"[]",
			"{}",
			"""
			{"snack":"SUSHI","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":5}""",
			"""
			{"snack":0,"side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":5}""",
			"""
			{"snack":"BOBA","side":"buy","type":"LIMIT","limitPriceInCents":200,"quantity":5}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":0}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":-5}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":1.5}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":"5"}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":99999999999999999999}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":-1,"quantity":5}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","quantity":5}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"MARKET","limitPriceInCents":200,"quantity":5}""",
			"""
			{"snack":"BOBA","side":"BUY","type":"LIMIT","limitPriceInCents":200,"quantity":5,"discount":true}""");

	private final Random random;

	private final RandomOrders orders;

	public Butterfingers(Random random) {
		this.random = random;
		this.orders = new RandomOrders(random);
	}

	@Override
	public String name() {
		return "butterfingers";
	}

	@Override
	public void act(ExchangeClient exchange) {
		exchange.placeRaw(name(), orders.requestId(), BROKEN_ORDERS.get(random.nextInt(BROKEN_ORDERS.size())));
	}

}
