package io.github.zuyishinlala.snax.prices;

public class CircuitOpenException extends RuntimeException {

	CircuitOpenException(String name) {
		super("Not calling " + name + " because it keeps failing");
	}

}
