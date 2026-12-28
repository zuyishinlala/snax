package io.github.zuyishinlala.snax.tax;

import java.util.Comparator;

import org.springframework.stereotype.Component;

@Component
class HighestCostFirst implements LotMethod {

	@Override
	public String name() {
		return "HIFO";
	}

	@Override
	public Comparator<Lot> sellFirst() {
		return Comparator.comparingLong(Lot::costInCents).reversed().thenComparing(Lot::acquiredOn).thenComparing(Lot::id);
	}

}
