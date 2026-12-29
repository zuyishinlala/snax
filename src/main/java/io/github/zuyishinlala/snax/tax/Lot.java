package io.github.zuyishinlala.snax.tax;

import java.time.LocalDate;

/** Shares bought together. The cost is for one share. */
public record Lot(long id, LocalDate acquiredOn, long costInCents, long remaining) {
}
