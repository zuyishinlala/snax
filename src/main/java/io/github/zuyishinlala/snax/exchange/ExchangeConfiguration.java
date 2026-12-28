package io.github.zuyishinlala.snax.exchange;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.zuyishinlala.snax.engine.LockMatchingEngine;
import io.github.zuyishinlala.snax.engine.MatchingEngine;

@Configuration(proxyBeanMethods = false)
class ExchangeConfiguration {

	@Bean
	MatchingEngine matchingEngine() {
		return new LockMatchingEngine();
	}

}
