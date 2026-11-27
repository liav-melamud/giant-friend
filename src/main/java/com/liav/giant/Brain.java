package com.liav.giant;

import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Her "brain" for words she doesn't know: a small AI model (Gemma 4 E2B) that runs on this computer
 * through llama.cpp, with no internet. It turns a free sentence ("נפצעתי") into one of her commands
 * ("תרפאי אותי"), or gives a short friendly answer for plain talk.
 */
final class Brain {
	private Brain() {}

	record Answer(String command, String reply) {}

	private static final Path HOME = Path.of(System.getProperty("user.home"), ".giantfriend", "brain");
	private static final Path MODEL = HOME.resolve("gemma-e2b.gguf");
	private static final String[] SERVERS = {"/opt/homebrew/bin/llama-server", "/usr/local/bin/llama-server"};

	private static volatile Process server;
	private static volatile int port;
	private static volatile boolean ready;
	private static String prompt;
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

	/** Is the brain installed on this computer? */
	static boolean installed() {
		for (String s : SERVERS) if (Files.isExecutable(Path.of(s))) return Files.exists(MODEL);
		return false;
	}

	private static volatile long lastUsed = System.currentTimeMillis();
	private static final long IDLE_MS = 4 * 60 * 1000;

	/** Frees the memory (3 GB!) when she hasn't needed her brain for a few minutes. */
	static void idleCheck() {
		if (ready && System.currentTimeMillis() - lastUsed > IDLE_MS) {
			GiantFriendMod.LOGGER.info("Giant brain resting (not used for a while) - memory freed");
			stop();
		}
	}

	/** Ready to answer? If the model stopped for some reason, it starts again by itself. */
	static boolean available() {
		Process p = server;
		if (ready && (p == null || !p.isAlive())) {
			ready = false;
			GiantFriendMod.LOGGER.warn("Giant brain stopped - starting it again");
			restartLater();
		}
		return ready;
	}

	private static volatile long lastRestart;

	private static void restartLater() {
		if (System.currentTimeMillis() - lastRestart < 20000) return;
		lastRestart = System.currentTimeMillis();
		Thread t = new Thread(() -> {
			stop();
			start();
		}, "giant-brain-restart");
		t.setDaemon(true);
		t.start();
	}

	/** Starts the model in the background (takes a few seconds). */
	static synchronized void start() {
		if (server != null && server.isAlive()) return;
		String bin = null;
		for (String s : SERVERS) if (Files.isExecutable(Path.of(s))) bin = s;
		if (bin == null || !Files.exists(MODEL)) {
			GiantFriendMod.LOGGER.info("Giant brain not installed (llama-server or model missing) - she'll only know her own words");
			return;
		}
		try (InputStream in = Brain.class.getResourceAsStream("/assets/giantfriend/brain_prompt.txt")) {
			prompt = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			try (ServerSocket s = new ServerSocket(0)) {
				port = s.getLocalPort();
			}
			server = new ProcessBuilder("/usr/bin/nice", "-n", "8", bin, "-m", MODEL.toString(), "--host", "127.0.0.1", "--port", String.valueOf(port),
					"-c", "8192", "-np", "1", "-ngl", "99", "-t", "4", "--reasoning-budget", "0")
					.redirectErrorStream(true).redirectOutput(HOME.resolve("server.log").toFile()).start();
			Runtime.getRuntime().addShutdownHook(new Thread(Brain::stop));
			Thread t = new Thread(Brain::waitUntilReady, "giant-brain-start");
			t.setDaemon(true);
			t.start();
		} catch (IOException e) {
			GiantFriendMod.LOGGER.warn("Giant brain failed to start: {}", e.toString());
		}
	}

	private static void waitUntilReady() {
		for (int i = 0; i < 120 && server != null && server.isAlive(); i++) {
			try {
				var r = HTTP.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/health")).timeout(Duration.ofSeconds(2)).build(),
						HttpResponse.BodyHandlers.ofString());
				if (r.statusCode() == 200 && r.body().contains("ok")) {
					ready = true;
					GiantFriendMod.LOGGER.info("Giant brain ready on port {}", port);
					return;
				}
			} catch (Exception ignored) {
			}
			try {
				Thread.sleep(1000);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	static synchronized void stop() {
		ready = false;
		Process p = server;
		server = null;
		if (p != null) {
			p.destroy();
			try {
				if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly();
			} catch (InterruptedException e) {
				p.destroyForcibly();
			}
		}
	}

	/** Asks the model what the message means. The callback runs on a background thread (null = no idea). */
	static void ask(String message, Consumer<Answer> callback) {
		lastUsed = System.currentTimeMillis();
		if (!available()) {
			// the brain sleeps when not needed - wake it up and ask when it's ready (a few seconds)
			start();
			Thread t = new Thread(() -> {
				for (int i = 0; i < 40 && !ready; i++) {
					try { Thread.sleep(500); } catch (InterruptedException e) { return; }
				}
				if (ready) ask(message, callback);
				else callback.accept(null);
			}, "giant-brain-wake");
			t.setDaemon(true);
			t.start();
			return;
		}
		JsonObject body = new JsonObject();
		JsonArray msgs = new JsonArray();
		msgs.add(msg("system", prompt));
		msgs.add(msg("user", message));
		body.add("messages", msgs);
		body.addProperty("temperature", 0.2);
		body.addProperty("max_tokens", 120);
		JsonObject schema = JsonParser.parseString(
				"{\"type\":\"object\",\"properties\":{\"command\":{\"type\":\"string\"},\"reply\":{\"type\":\"string\"}},\"required\":[\"command\",\"reply\"]}")
				.getAsJsonObject();
		JsonObject js = new JsonObject();
		js.addProperty("name", "answer");
		js.add("schema", schema);
		JsonObject fmt = new JsonObject();
		fmt.addProperty("type", "json_schema");
		fmt.add("json_schema", js);
		body.add("response_format", fmt);

		HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/chat/completions"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
		HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).whenComplete((r, err) -> {
			Answer a = null;
			try {
				if (err == null && r.statusCode() == 200) {
					String content = JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("choices").get(0)
							.getAsJsonObject().getAsJsonObject("message").get("content").getAsString();
					JsonObject o = JsonParser.parseString(content).getAsJsonObject();
					String command = o.has("command") ? clean(o.get("command").getAsString()) : "";
					String reply = o.has("reply") ? clean(o.get("reply").getAsString()) : "";
					GiantFriendMod.LOGGER.info("brain: '{}' -> command='{}' reply='{}'", message, command, reply);
					a = new Answer(command, reply);
				} else {
					GiantFriendMod.LOGGER.warn("brain request failed: {} {}", err, r == null ? "" : r.statusCode() + " " + r.body());
					if (err != null) restartLater(); // can't reach it - restart
				}
			} catch (Exception e) {
				GiantFriendMod.LOGGER.warn("brain answer unreadable: {}", e.toString());
			}
			callback.accept(a);
		});
	}

	private static JsonObject msg(String role, String content) {
		JsonObject o = new JsonObject();
		o.addProperty("role", role);
		o.addProperty("content", content);
		return o;
	}

	private static String clean(String s) {
		s = s.replaceAll("[\\r\\n]+", " ").trim();
		return s.length() > 160 ? s.substring(0, 160) : s;
	}
}
