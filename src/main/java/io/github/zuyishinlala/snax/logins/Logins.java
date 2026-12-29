package io.github.zuyishinlala.snax.logins;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
class Logins implements UserDetailsService {

	static final String TRADER = "TRADER";

	static final String OPERATIONS = "OPERATIONS";

	private final JdbcClient jdbc;

	private final PasswordEncoder passwords;

	Logins(JdbcClient jdbc, PasswordEncoder passwords) {
		this.jdbc = jdbc;
		this.passwords = passwords;
	}

	/** Leaves an existing login as it is. */
	void add(String name, String password, String role) {
		if (jdbc.sql("select 1 from logins where name = :name").param("name", name).query().rowSet().next()) {
			return;
		}
		jdbc.sql("""
				insert into logins (name, password_hash, role, trader_id)
				values (:name, :hash, :role, (select id from traders where name = :name))
				on conflict (name) do nothing
				""").param("name", name).param("hash", passwords.encode(password)).param("role", role).update();
	}

	@Override
	public UserDetails loadUserByUsername(String name) {
		return jdbc.sql("select password_hash, role from logins where name = :name")
			.param("name", name)
			.query((row, number) -> User.withUsername(name)
				.password(row.getString("password_hash"))
				.roles(row.getString("role"))
				.build())
			.optional()
			.orElseThrow(() -> new UsernameNotFoundException("No login called " + name));
	}

}
