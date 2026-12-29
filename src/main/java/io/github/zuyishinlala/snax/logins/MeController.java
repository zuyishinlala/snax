package io.github.zuyishinlala.snax.logins;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MeController {

	/** Empty for someone who hasn't signed in. */
	@GetMapping("/api/me")
	ResponseEntity<Me> me(Authentication login) {
		if (login == null) {
			return ResponseEntity.noContent().build();
		}
		boolean operations = login.getAuthorities()
			.stream()
			.anyMatch(authority -> ("ROLE_" + Logins.OPERATIONS).equals(authority.getAuthority()));
		return ResponseEntity.ok(new Me(login.getName(), operations ? Logins.OPERATIONS : Logins.TRADER));
	}

	record Me(String name, String role) {
	}

}
