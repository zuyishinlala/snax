package io.github.zuyishinlala.snax.prices;

import java.util.List;

import io.github.zuyishinlala.snax.engine.Snack;

/** Silly news about one snack. {@code wanted} says whether people now want more of it or less. */
public record Headline(String text, Snack snack, boolean wanted) {

	static final List<Headline> ALL = List.of(
			new Headline("Office fridge raided, TACO demand soars", Snack.TACO, true),
			new Headline("Intern finds secret stash, BOBA buyers vanish", Snack.BOBA, false),
			new Headline("All-hands runs past lunch, RAMEN hits the spot", Snack.RAMEN, true),
			new Headline("Microwave out of order, RAMEN left cold", Snack.RAMEN, false),
			new Headline("Manager says MOCHI counts as a vegetable", Snack.MOCHI, true),
			new Headline("MOCHI stuck to quarterly report", Snack.MOCHI, false),
			new Headline("Cheese dispenser fixed, NACHO traders weep with joy", Snack.NACHO, true),
			new Headline("NACHO crumbs found in server room", Snack.NACHO, false),
			new Headline("Seagull seen near trading floor, FRIES disappear", Snack.FRIES, true),
			new Headline("New year's diets begin, FRIES feel the heat", Snack.FRIES, false),
			new Headline("Giant straws back in stock, BOBA bubbles over", Snack.BOBA, true),
			new Headline("Taco Tuesday moved to Thursday, TACO holders confused", Snack.TACO, false));

}
