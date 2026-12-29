package io.github.zuyishinlala.snax.tax;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.zuyishinlala.snax.exchange.RequestRejectedException;
import io.github.zuyishinlala.snax.exchange.RequestRejectedException.Reason;
import io.github.zuyishinlala.snax.tax.TaxReports.Gains;

@RestController
@RequestMapping("/api/traders/{trader}")
class TaxController {

	private final TaxLots lots;

	private final TaxReports reports;

	TaxController(TaxLots lots, TaxReports reports) {
		this.lots = lots;
		this.reports = reports;
	}

	@GetMapping("/lots")
	List<TaxLots.OpenLot> lots(@PathVariable String trader) {
		return lots.openLots(trader);
	}

	/** Applies to the sales that settle from now on. */
	@PutMapping("/lot-method/{method}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void chooseMethod(@PathVariable String trader, @PathVariable String method) {
		lots.chooseMethod(trader, method);
	}

	@GetMapping("/tax-report")
	TaxReport report(@PathVariable String trader, @RequestParam int year) {
		if (year < 1900 || year > 9999) {
			throw new RequestRejectedException(Reason.INVALID, "The year must be between 1900 and 9999");
		}
		Gains gains = reports.inSql(year).getOrDefault(trader, new Gains(0, 0));
		return new TaxReport("Demo only. Not tax advice.", trader, year, gains.shortTermInCents(),
				gains.longTermInCents());
	}

	record TaxReport(String notice, String trader, int year, long shortTermGainInCents, long longTermGainInCents) {
	}

}
