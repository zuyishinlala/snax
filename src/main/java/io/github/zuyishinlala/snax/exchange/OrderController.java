package io.github.zuyishinlala.snax.exchange;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.zuyishinlala.snax.exchange.Exchange.PlacedOrder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/traders/{trader}/orders")
class OrderController {

	private final Exchange exchange;

	OrderController(Exchange exchange) {
		this.exchange = exchange;
	}

	@PostMapping
	ResponseEntity<OrderView> place(@PathVariable String trader,
			@RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String requestId,
			@Valid @RequestBody OrderRequest request) {
		PlacedOrder placed = exchange.place(trader, requestId, request);
		if (!placed.created()) {
			return ResponseEntity.ok(placed.order());
		}
		URI location = URI.create("/api/traders/" + trader + "/orders/" + placed.order().id());
		return ResponseEntity.created(location).body(placed.order());
	}

	@GetMapping("/{orderId}")
	OrderView get(@PathVariable String trader, @PathVariable long orderId) {
		return exchange.get(trader, orderId);
	}

	@DeleteMapping("/{orderId}")
	OrderView cancel(@PathVariable String trader, @PathVariable long orderId) {
		return exchange.cancel(trader, orderId);
	}

}
