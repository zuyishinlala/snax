package io.github.zuyishinlala.snax.bots;

import java.util.Arrays;
import java.util.stream.Stream;

import org.springframework.boot.SpringApplication;
import org.springframework.context.annotation.Import;

/** Only the bots, as their own program, so they carry on when the exchange is killed. */
@Import(BotRunner.class)
public class BotApplication {

	public static void main(String[] args) {
		Stream<String> settings = Stream.of("--snax.bots.enabled=true", "--spring.main.web-application-type=none",
				"--spring.main.keep-alive=true", "--spring.docker.compose.enabled=false");
		SpringApplication.run(BotApplication.class, Stream.concat(settings, Arrays.stream(args)).toArray(String[]::new));
	}

}
