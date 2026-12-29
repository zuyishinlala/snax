package io.github.zuyishinlala.snax.rules;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.springframework.stereotype.Component;

import io.github.zuyishinlala.snax.Recent;

@Component
public class RuleReports {

	private static final Duration MAX_AGE = Duration.ofSeconds(2);

	private final Recent<Report> reports;

	RuleReports(GoldenRules rules, Clock clock) {
		this.reports = new Recent<>(() -> {
			Map<String, Long> violations = rules.violations();
			return new Report(violations.isEmpty(), violations, rules.inTransit(), clock.instant());
		}, MAX_AGE, clock);
	}

	public Report latest() {
		return reports.get();
	}

	public record Report(boolean allHold, Map<String, Long> violations, Map<String, Long> inTransit, Instant checkedAt) {
	}

}
