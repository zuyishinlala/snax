package io.github.zuyishinlala.snax.tax;

import java.util.Comparator;

/** Decides which lots a sale uses up first. To add a method, add a class; nothing else has to change. */
public interface LotMethod {

	String name();

	Comparator<Lot> sellFirst();

}
