package io.github.zuyishinlala.snax.tax;

import java.util.Comparator;

import org.springframework.stereotype.Component;

@Component
class OldestFirst implements LotMethod {

	@Override
	public String name() {
		return "FIFO";
	}

	@Override
	public Comparator<Lot> sellFirst() {
		return Comparator.comparing(Lot::acquiredOn).thenComparing(Lot::id);
	}

}
