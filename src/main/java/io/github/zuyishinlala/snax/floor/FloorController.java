package io.github.zuyishinlala.snax.floor;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.zuyishinlala.snax.Recent;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.floor.Leaderboard.Standing;
import io.github.zuyishinlala.snax.foodfight.FoodFight;
import io.github.zuyishinlala.snax.market.MarketClock;
import io.github.zuyishinlala.snax.prices.SnackPrices;
import io.github.zuyishinlala.snax.prices.SnackPrices.Prices;
import io.github.zuyishinlala.snax.rules.RuleReports;
import io.github.zuyishinlala.snax.rules.RuleReports.Report;

/** Everything the page shows, in one request. */
@RestController
class FloorController {

	private static final int LEVELS = 8;

	private static final int TRADES = 12;

	private static final Duration LEADERBOARD_AGE = Duration.ofSeconds(2);

	private final JdbcClient jdbc;

	private final MarketClock market;

	private final SnackPrices prices;

	private final RuleReports rules;

	private final FoodFight foodFight;

	private final Recent<List<Standing>> standings;

	FloorController(JdbcClient jdbc, MarketClock market, SnackPrices prices, RuleReports rules, FoodFight foodFight,
			Leaderboard leaderboard, Clock clock) {
		this.jdbc = jdbc;
		this.market = market;
		this.prices = prices;
		this.rules = rules;
		this.foodFight = foodFight;
		this.standings = new Recent<>(() -> leaderboard.standings(prices.latest().pricesInCents()), LEADERBOARD_AGE, clock);
	}

	@GetMapping("/api/floor")
	Floor floor(@RequestParam(defaultValue = "BOBA") Snack snack) {
		return new Floor(market.today(), prices.latest(), book(snack), recentTrades(), standings.get(), rules.latest(),
				foodFight.status());
	}

	/** Read from the database, because asking the order book itself would mean waiting for its lock. */
	private Book book(Snack snack) {
		List<Level> levels = jdbc.sql("""
				select side, limit_price_in_cents as price_in_cents, sum(remaining) as quantity
				from orders
				where snack = :snack and status = 'OPEN'
				group by side, limit_price_in_cents
				""").param("snack", snack.name()).query(Level.class).list();
		Comparator<Level> cheapestFirst = Comparator.comparingLong(Level::priceInCents);
		return new Book(snack, best(levels, Side.BUY, cheapestFirst.reversed()), best(levels, Side.SELL, cheapestFirst));
	}

	private static List<Level> best(List<Level> levels, Side side, Comparator<Level> bestFirst) {
		return levels.stream().filter(level -> level.side() == side).sorted(bestFirst).limit(LEVELS).toList();
	}

	private List<RecentTrade> recentTrades() {
		return jdbc.sql("select id, snack, price_in_cents, quantity from trades order by id desc limit :limit")
			.param("limit", TRADES)
			.query(RecentTrade.class)
			.list();
	}

	record Floor(LocalDate today, Prices prices, Book book, List<RecentTrade> trades, List<Standing> leaderboard,
			Report rules, FoodFight.Status foodFight) {
	}

	record Book(Snack snack, List<Level> buyers, List<Level> sellers) {
	}

	record Level(Side side, long priceInCents, long quantity) {
	}

	record RecentTrade(long id, Snack snack, long priceInCents, long quantity) {
	}

}
