package io.github.zuyishinlala.snax.bots;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.zuyishinlala.snax.IntegrationTest;

class BotsTest extends IntegrationTest {

	@Test
	void doubleDipperSendsAThousandOrdersTwiceAndAThousandExist() {
		DoubleDipper bot = new DoubleDipper(seeded("DoubleDipper"));

		for (int order = 0; order < 1_000; order++) {
			bot.act(client);
		}

		assertThat(count("orders")).isEqualTo(1_000);
		assertGoldenRulesHold();
	}

	@Test
	void pickyEaterLeavesOnlyTheOrdersItKept() {
		PickyEater bot = new PickyEater(seeded("PickyEater"));

		for (int order = 0; order < 300; order++) {
			bot.act(client);
		}

		assertThat(count("orders")).isEqualTo(300);
		assertThat(count("orders where status = 'CANCELLED'")).isGreaterThan(200);
		assertGoldenRulesHold();
	}

	@Test
	void midnightSnackersFloodArrivesInFull() {
		open("midnight-snacker", 1_000_000, 1_000);

		new MidnightSnacker(seeded("MidnightSnacker")).flood(client);

		assertThat(count("orders")).isEqualTo(MidnightSnacker.ORDERS_IN_A_FLOOD);
		assertThat(count("trades")).isPositive();
		waitForMessages();
		assertGoldenRulesHold();
	}

	static List<String> brokenOrders() {
		return Butterfingers.BROKEN_ORDERS;
	}

	@ParameterizedTest
	@MethodSource("brokenOrders")
	void butterfingersIsRefusedEveryTime(String brokenOrder) {
		assertThat(client.placeRaw("butterfingers", "oops", brokenOrder).status()).isEqualTo(400);
		assertThat(count("orders")).isZero();
	}

	private static Random seeded(String bot) {
		long seed = Long.getLong("snax.seed", System.nanoTime());
		System.out.println(bot + " seed: " + seed);
		return new Random(seed);
	}

}
