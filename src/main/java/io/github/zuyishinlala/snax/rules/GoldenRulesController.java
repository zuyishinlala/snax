package io.github.zuyishinlala.snax.rules;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.zuyishinlala.snax.rules.RuleReports.Report;

@RestController
class GoldenRulesController {

	private final RuleReports reports;

	GoldenRulesController(RuleReports reports) {
		this.reports = reports;
	}

	@GetMapping("/api/golden-rules")
	Report check() {
		return reports.latest();
	}

}
