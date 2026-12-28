package io.github.zuyishinlala.snax.tax;

import java.util.ArrayList;
import java.util.List;

public final class LotMatcher {

	private LotMatcher() {
	}

	public static List<LotUse> sell(List<Lot> openLots, long quantity, LotMethod method) {
		List<LotUse> uses = new ArrayList<>();
		long left = quantity;
		for (Lot lot : openLots.stream().sorted(method.sellFirst()).toList()) {
			if (left == 0) {
				break;
			}
			long used = Math.min(left, lot.remaining());
			uses.add(new LotUse(lot, used));
			left -= used;
		}
		if (left > 0) {
			throw new IllegalArgumentException("The lots are " + left + " shares short of " + quantity);
		}
		return uses;
	}

	public record LotUse(Lot lot, long quantity) {
	}

}
