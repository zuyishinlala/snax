package io.github.zuyishinlala.snax.logins;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Who can do what. Anyone can watch the market. A trader can use only their own account. Operations can look at every
 * account and start a Food Fight, but can't trade. Whatever isn't listed here is refused.
 */
@Configuration(proxyBeanMethods = false)
class AccessRules {

	private static final String[] PAGE = { "/", "/index.html", "/favicon.svg", "/assets/**" };

	private static final String[] MARKET = { "/api/floor", "/api/market", "/api/prices", "/api/golden-rules", "/api/me",
			"/actuator/health" };

	private static final String CONTENT_SECURITY_POLICY = "default-src 'self'; style-src 'self' 'unsafe-inline'; "
			+ "font-src 'self' data:; img-src 'self' data:; frame-ancestors 'none'";

	@Bean
	SecurityFilterChain checkEveryRequest(HttpSecurity http) throws Exception {
		AuthenticationEntryPoint signInFirst = (request, response, e) -> refuse(response, e);
		http.authorizeHttpRequests(requests -> requests
			.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
			.requestMatchers(HttpMethod.GET, PAGE).permitAll()
			.requestMatchers(HttpMethod.GET, MARKET).permitAll()
			.requestMatchers(HttpMethod.GET, "/api/traders/{trader}/**")
				.access(AuthorizationManagers.anyOf(thatTrader(), operations()))
			.requestMatchers("/api/traders/{trader}/**").access(thatTrader())
			.requestMatchers("/api/operations/**").access(operations())
			.anyRequest().denyAll());
		http.formLogin(form -> form.loginProcessingUrl("/api/login")
			.successHandler((request, response, login) -> response.setStatus(HttpStatus.NO_CONTENT.value()))
			.failureHandler((request, response, e) -> refuse(response, e)));
		http.logout(logout -> logout.logoutUrl("/api/logout")
			.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
		// Remembering the login in a session saves hashing the password on every request, which is slow on purpose.
		http.httpBasic(basic -> basic.authenticationEntryPoint(signInFirst)
			.securityContextRepository(new HttpSessionSecurityContextRepository()));
		http.exceptionHandling(errors -> errors.authenticationEntryPoint(signInFirst));
		// Another site can make a browser send our cookie, but not an Authorization header, so the bots need no token.
		http.csrf(csrf -> csrf.spa()
			.ignoringRequestMatchers(request -> request.getHeader(HttpHeaders.AUTHORIZATION) != null));
		http.headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(CONTENT_SECURITY_POLICY)));
		return http.build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	/** When the logins can't be read, the password may well be right, so this must not say that it's wrong. */
	private static void refuse(HttpServletResponse response, AuthenticationException e) {
		if (e instanceof AuthenticationServiceException) {
			response.setHeader(HttpHeaders.RETRY_AFTER, "1");
			response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
		}
		else {
			response.setStatus(HttpStatus.UNAUTHORIZED.value());
		}
	}

	private static AuthorizationManager<RequestAuthorizationContext> thatTrader() {
		return AuthorizationManagers.allOf(AuthorityAuthorizationManager.hasRole(Logins.TRADER),
				(login, request) -> new AuthorizationDecision(
						login.get().getName().equals(request.getVariables().get("trader"))));
	}

	private static AuthorizationManager<RequestAuthorizationContext> operations() {
		return AuthorityAuthorizationManager.hasRole(Logins.OPERATIONS);
	}

}
