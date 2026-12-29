package io.github.zuyishinlala.snax.foodfight;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.zuyishinlala.snax.exchange.RequestRejectedException;
import io.github.zuyishinlala.snax.exchange.RequestRejectedException.Reason;

@RestController
class FoodFightController {

	private final FoodFight foodFight;

	FoodFightController(FoodFight foodFight) {
		this.foodFight = foodFight;
	}

	@PostMapping("/api/operations/food-fight")
	@ResponseStatus(HttpStatus.ACCEPTED)
	FoodFight.Status start() {
		if (!foodFight.start()) {
			throw new RequestRejectedException(Reason.CONFLICT, "A Food Fight is already going on");
		}
		return foodFight.status();
	}

}
