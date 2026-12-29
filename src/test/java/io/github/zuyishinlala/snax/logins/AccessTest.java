package io.github.zuyishinlala.snax.logins;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.zuyishinlala.snax.IntegrationTest;
import io.github.zuyishinlala.snax.engine.Side;
import io.github.zuyishinlala.snax.engine.Snack;
import io.github.zuyishinlala.snax.exchange.OrderRequest;

class AccessTest extends IntegrationTest {

	private static final String ORDER = """
			{"snack":"BOBA","side":"SELL","type":"LIMIT","limitPriceInCents":205,"quantity":5}""";

	private final CookieManager cookies = new CookieManager();

	private final HttpClient browser = HttpClient.newBuilder().cookieHandler(cookies).build();

	private final HttpClient noCookies = HttpClient.newHttpClient();

	@ParameterizedTest
	@ValueSource(strings = { "account", "lots", "tax-report?year=2026", "orders/1" })
	void traderSeesTheirOwnAccountAndNobodyElses(String page) throws Exception {
		long id = client.place("ana", "s1", order()).order().orElseThrow().id();
		String path = page.replace("orders/1", "orders/" + id);

		assertThat(get("ana", "/api/traders/ana/" + path).statusCode()).isEqualTo(200);
		HttpResponse<String> refused = get("ben", "/api/traders/ana/" + path);
		assertThat(refused.statusCode()).isEqualTo(403);
		assertThat(refused.body()).doesNotContain("InCents", "shares", "quantity");
	}

	@ParameterizedTest
	@ValueSource(strings = { "/api/traders/ana/account/", "/api/traders//ana/account", "/api/traders/ben/../ana/account",
			"/api/traders/ben/%2e%2e/ana/account", "/api/traders/%61na/account", "/api/traders/ana;x=ben/account",
			"/api/traders/ANA/account", "/api/traders/ana%2Faccount", "/API/traders/ana/account",
			"/api/traders/ana/account?trader=ben", "/api/traders/ana/account.json", "/api/traders/ben%00/account" })
	void oddWaysOfWritingTheAddressDoNotGetPastTheRules(String path) throws Exception {
		HttpResponse<String> reply = get("ben", path);

		assertThat(reply.statusCode()).isIn(400, 403, 404);
		assertThat(reply.body()).doesNotContain("cashInCents");
	}

	@Test
	void traderCannotTradeOrCancelAsSomeoneElse() throws Exception {
		long id = client.place("ana", "s1", order()).order().orElseThrow().id();

		assertThat(send("ben", "POST", "/api/traders/ana/orders", ORDER).statusCode()).isEqualTo(403);
		assertThat(send("ben", "DELETE", "/api/traders/ana/orders/" + id, "").statusCode()).isEqualTo(403);
		assertThat(count("orders where status = 'OPEN'")).isEqualTo(1);
	}

	@Test
	void operationsCanLookButNotTrade() throws Exception {
		assertThat(get("operations", "/api/traders/ana/account").statusCode()).isEqualTo(200);
		assertThat(send("operations", "POST", "/api/traders/ana/orders", ORDER).statusCode()).isEqualTo(403);
		assertThat(send("operations", "POST", "/api/traders/operations/orders", ORDER).statusCode()).isEqualTo(403);
		assertThat(count("orders")).isZero();
	}

	@Test
	void strangersAndWrongPasswordsGetNothingButTheMarket() throws Exception {
		assertThat(browser.send(request("/api/traders/ana/account").build(), BodyHandlers.ofString()).statusCode())
			.isEqualTo(401);
		assertThat(browser.send(request("/api/floor").build(), BodyHandlers.ofString()).statusCode()).isEqualTo(200);
		assertThat(browser.send(request("/api/me").build(), BodyHandlers.ofString()).statusCode()).isEqualTo(204);
		assertThat(get("nobody", "/api/traders/ana/account").statusCode()).isEqualTo(401);
		HttpRequest wrongPassword = request("/api/traders/ana/account").header("Authorization", basic("ana", "taco"))
			.build();
		assertThat(noCookies.send(wrongPassword, BodyHandlers.ofString()).statusCode()).isEqualTo(401);
	}

	@ParameterizedTest
	@ValueSource(strings = { "/actuator", "/actuator/env", "/api/operations", "/api/traders", "/anything-else" })
	void whatIsNotListedIsRefused(String path) throws Exception {
		assertThat(get("ana", path).statusCode()).isEqualTo(403);
	}

	@Test
	void onlyTheTraderChoosesHowTheirLotsAreSold() throws Exception {
		assertThat(send("ben", "PUT", "/api/traders/ana/lot-method/HIFO", "").statusCode()).isEqualTo(403);
		assertThat(send("operations", "PUT", "/api/traders/ana/lot-method/HIFO", "").statusCode()).isEqualTo(403);
		assertThat(send("ana", "PUT", "/api/traders/ana/lot-method/LUCKY", "").statusCode()).isEqualTo(400);
		assertThat(count("traders where lot_method <> 'FIFO'")).isZero();

		assertThat(send("ana", "PUT", "/api/traders/ana/lot-method/HIFO", "").statusCode()).isEqualTo(204);

		assertThat(count("traders where lot_method = 'HIFO' and name = 'ana'")).isEqualTo(1);
	}

	@Test
	void brokenDatabaseIsNotReportedAsAWrongPassword() throws Exception {
		browser.send(request("/api/me").build(), BodyHandlers.ofString());
		jdbc.sql("alter table logins rename to logins_out_of_reach").update();
		try {
			assertThat(get("ana", "/api/traders/ana/account").statusCode()).isEqualTo(503);
			assertThat(signIn("ana", PASSWORD, token())).isEqualTo(503);
		}
		finally {
			jdbc.sql("alter table logins_out_of_reach rename to logins").update();
		}
		assertThat(get("ana", "/api/traders/ana/account").statusCode()).isEqualTo(200);
	}

	@Test
	void pageSignsInWithACookieAndCannotPostWithoutTheToken() throws Exception {
		browser.send(request("/api/me").build(), BodyHandlers.ofString());
		assertThat(signIn("ana", PASSWORD, "wrong token")).isEqualTo(403);
		assertThat(signIn("ana", "taco", token())).isEqualTo(401);
		assertThat(signIn("ana", PASSWORD, token())).isEqualTo(204);

		assertThat(browser.send(request("/api/me").build(), BodyHandlers.ofString()).body()).contains("ana", "TRADER");
		assertThat(browser.send(request("/api/traders/ana/account").build(), BodyHandlers.ofString()).statusCode())
			.isEqualTo(200);
		assertThat(browser.send(request("/api/traders/ben/account").build(), BodyHandlers.ofString()).statusCode())
			.isEqualTo(403);
		HttpRequest.Builder order = request("/api/traders/ana/orders").header("Idempotency-Key", "from-the-page")
			.header("Content-Type", "application/json")
			.POST(BodyPublishers.ofString(ORDER));
		assertThat(browser.send(order.build(), BodyHandlers.ofString()).statusCode()).isEqualTo(403);
		assertThat(browser.send(order.header("X-XSRF-TOKEN", token()).build(), BodyHandlers.ofString()).statusCode())
			.isEqualTo(201);

		HttpRequest signOut = request("/api/logout").header("X-XSRF-TOKEN", token()).POST(BodyPublishers.noBody()).build();
		assertThat(browser.send(signOut, BodyHandlers.ofString()).statusCode()).isEqualTo(204);
		assertThat(browser.send(request("/api/traders/ana/account").build(), BodyHandlers.ofString()).statusCode())
			.isEqualTo(401);
	}

	private int signIn(String name, String password, String token) throws Exception {
		HttpRequest request = request("/api/login").header("X-XSRF-TOKEN", token)
			.header("Content-Type", "application/x-www-form-urlencoded")
			.POST(BodyPublishers.ofString("username=" + name + "&password=" + password))
			.build();
		int status = browser.send(request, BodyHandlers.ofString()).statusCode();
		browser.send(request("/api/me").build(), BodyHandlers.ofString());
		return status;
	}

	private String token() {
		return cookies.getCookieStore()
			.getCookies()
			.stream()
			.filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
			.map(HttpCookie::getValue)
			.findFirst()
			.orElseThrow();
	}

	private HttpResponse<String> get(String login, String path) throws Exception {
		return noCookies.send(request(path).header("Authorization", basic(login, PASSWORD)).build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> send(String login, String method, String path, String body) throws Exception {
		return noCookies.send(request(path).header("Authorization", basic(login, PASSWORD))
			.header("Idempotency-Key", "k1")
			.header("Content-Type", "application/json")
			.method(method, BodyPublishers.ofString(body))
			.build(), BodyHandlers.ofString());
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create(url + path));
	}

	private static String basic(String name, String password) {
		return "Basic " + Base64.getEncoder().encodeToString((name + ":" + password).getBytes(StandardCharsets.UTF_8));
	}

	private static OrderRequest order() {
		return OrderRequest.limit(Snack.BOBA, Side.SELL, 205, 5);
	}

}
