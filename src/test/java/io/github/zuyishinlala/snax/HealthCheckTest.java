package io.github.zuyishinlala.snax;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class HealthCheckTest {

	@LocalServerPort
	int port;

	@Test
	void reportsUpWhenTheDatabaseIsReachable() {
		RestTestClient client = RestTestClient.bindToServer()
			.baseUrl("http://localhost:" + port)
			.build();

		client.get()
			.uri("/actuator/health")
			.exchange()
			.expectStatus().isOk()
			.expectBody()
			.jsonPath("$.status").isEqualTo("UP");
	}

}
