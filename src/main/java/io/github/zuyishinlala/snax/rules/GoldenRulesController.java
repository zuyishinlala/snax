package io.github.zuyishinlala.snax.rules;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class GoldenRulesController {

	private final GoldenRules rules;

	GoldenRulesController(GoldenRules rules) {
		this.rules = rules;
	}

	@GetMapping("/api/golden-rules")
	Report check() {
		Map<String, Long> violations = rules.violations();
		return new Report(violations.isEmpty(), violations, rules.inTransit());
	}

	record Report(boolean allHold, Map<String, Long> violations, Map<String, Long> inTransit) {
	}

}
