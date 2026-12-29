package io.github.zuyishinlala.snax.ledger;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import io.github.zuyishinlala.snax.exchange.RequestRejectedException;
import io.github.zuyishinlala.snax.exchange.RequestRejectedException.Reason;

@RestController
class AccountController {

	private final Ledger ledger;

	AccountController(Ledger ledger) {
		this.ledger = ledger;
	}

	@GetMapping("/api/traders/{trader}/account")
	AccountView account(@PathVariable String trader) {
		Map<String, Long> balances = ledger.balances(trader);
		if (balances.isEmpty()) {
			throw new RequestRejectedException(Reason.NOT_FOUND, "No account for " + trader);
		}
		long cash = balances.remove(Ledger.CASH);
		return new AccountView(trader, cash, balances);
	}

	record AccountView(String trader, long cashInCents, Map<String, Long> shares) {
	}

}
