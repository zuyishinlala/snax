package io.github.zuyishinlala.snax.floor;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.ledger.Ledger;

/**
 * What each trader has gained from trading, with their shares counted at today's prices. One trader's gain is another's
 * loss, so the gains always add up to zero.
 */
@Component
class Leaderboard {

	private final JdbcClient jdbc;

	Leaderboard(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<Standing> standings(Map<Snack, Long> prices) {
		List<Change> changes = jdbc.sql("""
				select t.name as trader, a.asset, sum(p.amount) as amount
				from postings p
				join ledger_entries e on e.id = p.entry_id
				join accounts a on a.id = p.account_id
				join traders t on t.id = a.trader_id
				where e.trade_id is not null
				group by t.name, a.asset
				""").query(Change.class).list();
		return changes.stream()
			.collect(Collectors.groupingBy(Change::trader, Collectors.summingLong(change -> change.worth(prices))))
			.entrySet()
			.stream()
			.map(entry -> new Standing(entry.getKey(), entry.getValue()))
			.sorted(Comparator.comparingLong(Standing::gainInCents).reversed().thenComparing(Standing::trader))
			.toList();
	}

	private record Change(String trader, String asset, long amount) {

		long worth(Map<Snack, Long> prices) {
			return asset.equals(Ledger.CASH) ? amount : Math.multiplyExact(amount, prices.get(Snack.valueOf(asset)));
		}

	}

	record Standing(String trader, long gainInCents) {
	}

}
