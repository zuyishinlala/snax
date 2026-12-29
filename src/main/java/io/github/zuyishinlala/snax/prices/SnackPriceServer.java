package io.github.zuyishinlala.snax.prices;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.github.zuyishinlala.snax.engine.Snack;

/**
 * Plays the part of another company's price service. It runs as its own program in a Food Fight, and
 * {@code POST /trouble?delayMillis=3000&failPercent=50} makes it slow or unreliable.
 */
public class SnackPriceServer implements AutoCloseable {

	private static final long LOWEST = 100;

	private static final long HIGHEST = 400;

	private final Map<Snack, Long> prices = new ConcurrentHashMap<>();

	private final ScheduledExecutorService ticks = Executors
		.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("snack-prices").factory());

	private final HttpServer server;

	private final Random random;

	private volatile long delayMillis;

	private volatile int failPercent;

	public SnackPriceServer(int port, Random random) throws IOException {
		this.random = random;
		for (Snack snack : Snack.values()) {
			prices.put(snack, 200L);
		}
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.createContext("/prices", this::sendPrices);
		server.createContext("/trouble", this::startTrouble);
		server.start();
		ticks.scheduleAtFixedRate(this::movePrices, 1, 1, TimeUnit.SECONDS);
	}

	public static void main(String[] args) throws IOException {
		new SnackPriceServer(Integer.parseInt(args[0]), new Random());
	}

	public int port() {
		return server.getAddress().getPort();
	}

	public void misbehave(long delayMillis, int failPercent) {
		this.delayMillis = delayMillis;
		this.failPercent = failPercent;
	}

	@Override
	public void close() {
		ticks.shutdownNow();
		server.stop(0);
	}

	private void movePrices() {
		prices.replaceAll((snack, price) -> Math.clamp(price + random.nextInt(-3, 4), LOWEST, HIGHEST));
	}

	private void sendPrices(HttpExchange exchange) throws IOException {
		try {
			Thread.sleep(delayMillis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		if (random.nextInt(100) < failPercent) {
			reply(exchange, 500, "{}");
			return;
		}
		reply(exchange, 200, prices.entrySet()
			.stream()
			.map(entry -> "\"" + entry.getKey() + "\":" + entry.getValue())
			.collect(Collectors.joining(",", "{", "}")));
	}

	private void startTrouble(HttpExchange exchange) throws IOException {
		if (!exchange.getRequestMethod().equals("POST")) {
			reply(exchange, 405, "{}");
			return;
		}
		String query = exchange.getRequestURI().getQuery();
		misbehave(Long.parseLong(valueOf("delayMillis", query)), Integer.parseInt(valueOf("failPercent", query)));
		reply(exchange, 200, "{}");
	}

	private static String valueOf(String name, String query) {
		for (String part : (query == null ? "" : query).split("&")) {
			if (part.startsWith(name + "=")) {
				return part.substring(name.length() + 1);
			}
		}
		return "0";
	}

	private static void reply(HttpExchange exchange, int status, String json) throws IOException {
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, body.length);
		try (exchange) {
			exchange.getResponseBody().write(body);
		}
	}

}
