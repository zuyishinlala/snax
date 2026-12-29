package io.github.zuyishinlala.snax.logins;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** One login for each trader and one for operations. They share a password that anyone can read, so this is only a demo. */
@Component
class DemoLogins implements ApplicationRunner {

	private final JdbcClient jdbc;

	private final Logins logins;

	private final String password;

	DemoLogins(JdbcClient jdbc, Logins logins, @Value("${snax.logins.demo-password}") String password) {
		this.jdbc = jdbc;
		this.logins = logins;
		this.password = password;
	}

	@Override
	public void run(ApplicationArguments args) {
		for (String trader : jdbc.sql("select name from traders order by id").query(String.class).list()) {
			logins.add(trader, password, Logins.TRADER);
		}
		logins.add("operations", password, Logins.OPERATIONS);
	}

}
