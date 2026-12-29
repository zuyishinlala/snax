package io.github.zuyishinlala.snax.tax;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Works out the year-end gains twice, once in Java and once in SQL. The two must agree. */
@Component
public class TaxReports {

	private final JdbcClient jdbc;

	TaxReports(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public Map<String, Gains> inJava(int year) {
		Map<String, Gains> byTrader = new TreeMap<>();
		for (Sale sale : sales(year)) {
			long gain = (sale.priceInCents() - sale.costInCents()) * sale.quantity();
			Gains gains = Term.between(sale.acquiredOn(), sale.soldOn()) == Term.LONG
					? new Gains(0, gain)
					: new Gains(gain, 0);
			byTrader.merge(sale.trader(), gains, Gains::plus);
		}
		return byTrader;
	}

	public Map<String, Gains> inSql(int year) {
		Map<String, Gains> byTrader = new TreeMap<>();
		jdbc.sql("""
				select t.name,
				       coalesce(sum(gain) filter (where not long_term), 0)::bigint as short_term,
				       coalesce(sum(gain) filter (where long_term), 0)::bigint     as long_term
				from (select l.trader_id,
				             (s.price_in_cents - l.cost_in_cents) * s.quantity    as gain,
				             s.sold_on > (l.acquired_on + interval '1 year')::date as long_term
				      from lot_sales s
				      join tax_lots l on l.id = s.lot_id
				      where s.sold_on >= make_date(:year, 1, 1) and s.sold_on < make_date(:year + 1, 1, 1)) sales
				join traders t on t.id = sales.trader_id
				group by t.name
				""")
			.param("year", year)
			.query((row, number) -> byTrader.put(row.getString("name"),
					new Gains(row.getLong("short_term"), row.getLong("long_term"))))
			.list();
		return byTrader;
	}

	public List<Sale> sales(int year) {
		return jdbc.sql("""
				select t.name as trader, l.snack, l.acquired_on, s.sold_on, s.quantity, l.cost_in_cents, s.price_in_cents
				from lot_sales s
				join tax_lots l on l.id = s.lot_id
				join traders t on t.id = l.trader_id
				where s.sold_on between :first and :last
				order by s.id
				""")
			.param("first", LocalDate.of(year, 1, 1))
			.param("last", LocalDate.of(year, 12, 31))
			.query(Sale.class)
			.list();
	}

	public record Gains(long shortTermInCents, long longTermInCents) {

		Gains plus(Gains other) {
			return new Gains(shortTermInCents + other.shortTermInCents, longTermInCents + other.longTermInCents);
		}

	}

	public record Sale(String trader, String snack, LocalDate acquiredOn, LocalDate soldOn, long quantity,
			long costInCents, long priceInCents) {
	}

}
