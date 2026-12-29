package io.github.zuyishinlala.snax;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.client.RestTestClient;

class HealthCheckTest extends IntegrationTest {

	@Test
	void reportsUpWhenTheDatabaseIsReachable() {
		RestTestClient.bindToServer()
			.baseUrl(url)
			.build()
			.get()
			.uri("/actuator/health")
			.exchange()
			.expectStatus().isOk()
			.expectBody()
			.jsonPath("$.status").isEqualTo("UP");
	}

}
