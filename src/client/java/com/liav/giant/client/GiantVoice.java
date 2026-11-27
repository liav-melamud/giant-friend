package com.liav.giant.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Voice for the giant:
 *  - she SPEAKS: every "<ענקית> ..." chat line is read aloud with the macOS Hebrew voice (Carmit).
 *  - she HEARS: hold the push-to-talk key, talk, let go - your words are turned into a chat message
 *    by whisper.cpp (runs on your own computer, no internet).
 */
public final class GiantVoice {
	private GiantVoice() {}

	private static final boolean MAC = System.getProperty("os.name", "").toLowerCase().contains("mac");
	private static final ExecutorService SPEAKER = Executors.newSingleThreadExecutor(r -> daemon(r, "giant-tts"));
	private static final ExecutorService EARS = Executors.newSingleThreadExecutor(r -> daemon(r, "giant-stt"));

	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("giantfriend-voice");
	private static final Path HOME = Path.of(System.getProperty("user.home"), ".giantfriend");
	private static final List<String> WHISPER_BINS = List.of("/opt/homebrew/bin/whisper-cli", "/usr/local/bin/whisper-cli");

	private static volatile Mic mic;

	/** Where the sound comes from: the "ears" helper started from Terminal (has mic permission), or Java's own mic. */
	interface Mic {
		int read(byte[] b, int off, int len) throws IOException;
		void close();
	}

	private static Mic openMic() throws Exception {
		// 1) the ears helper (see "מיינקראפט עם מיקרופון" on the desktop)
		try {
			java.net.Socket s = new java.net.Socket();
			s.connect(new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 25601), 300);
			s.getOutputStream().write("MIC\n".getBytes(StandardCharsets.US_ASCII));
			s.getOutputStream().flush();
			java.io.InputStream in = s.getInputStream();
			LOG.info("mic: using the ears helper");
			return new Mic() {
				public int read(byte[] b, int off, int len) throws IOException { return in.read(b, off, len); }
				public void close() { try { s.close(); } catch (IOException ignored) {} }
			};
		} catch (IOException noHelper) {
			// 2) Java's own microphone (works only if macOS allows Minecraft)
		}
		TargetDataLine line = AudioSystem.getTargetDataLine(FORMAT);
		line.open(FORMAT);
		line.start();
		LOG.info("mic: using Java's own microphone");
		return new Mic() {
			public int read(byte[] b, int off, int len) { return line.read(b, off, len); }
			public void close() { line.stop(); line.close(); }
		};
	}
	private static volatile boolean speaking;
	private static volatile long speakingEnded;

	// ---------------- open mic: always listening, no key needed ----------------

	private static volatile boolean openMic;
	private static volatile Thread openMicThread;

	public static boolean toggleOpenMic() {
		openMic = !openMic;
		if (openMic) {
			warnedBlocked = false;
			Thread t = daemon(GiantVoice::openMicLoop, "giant-open-mic");
			openMicThread = t;
			t.start();
			local(smartMic ? "🎙️ מיקרופון פתוח (חכם): תתחיל כל משפט ב\"ענקית\" - למשל \"ענקית, תרימי אותי\" (V כדי לסגור)"
					: "🎙️ מיקרופון פתוח! פשוט תדבר והענקית תשמע (V כדי לסגור)");
		} else {
			local("🔇 המיקרופון נסגר (V כדי לפתוח שוב, או להחזיק H)");
		}
		return openMic;
	}

	/** Records all the time; every sentence you say (speech, then a short silence) is turned into a chat message. */
	private static void openMicLoop() {
		Mic line;
		try {
			line = openMic();
		} catch (Exception e) {
			openMic = false;
			local("🎤 לא הצלחתי לפתוח את המיקרופון: " + e.getMessage());
			return;
		}
		byte[] chunk = new byte[3200]; // 0.1 s
		ByteArrayOutputStream sentence = null;
		double noise = 300;
		int quiet = 0, loud = 0;
		try {
			while (openMic && Thread.currentThread() == openMicThread) {
				int n;
				try {
					n = line.read(chunk, 0, chunk.length);
				} catch (IOException e) {
					local("🎤 החיבור למיקרופון נותק. תלחץ V שוב.");
					openMic = false;
					break;
				}
				if (n < 0) {
					openMic = false;
					break;
				}
				if (n == 0) continue;
				// don't listen to her own voice coming out of the speakers
				if (speaking || System.currentTimeMillis() - speakingEnded < 600) {
					sentence = null;
					continue;
				}
				double rms = rms(chunk, n);
				boolean voice = rms > Math.max(120, noise * 2.5);
				if (!voice && sentence == null) noise = noise * 0.95 + rms * 0.05; // learn the room's background noise
				if (sentence == null) {
					if (voice) {
						sentence = new ByteArrayOutputStream();
						quiet = 0;
						loud = 0;
					} else continue;
				}
				sentence.write(chunk, 0, n);
				if (voice) { loud++; quiet = 0; } else quiet++;
				boolean done = quiet >= 8 || sentence.size() > 16000 * 2 * 12; // 0.8 s of silence, or 12 s max
				if (done) {
					byte[] audio = sentence.toByteArray();
					sentence = null;
					if (loud >= 4) { // at least ~0.4 s of real speech
						overlay("🤔 מבינה מה אמרת...");
						EARS.submit(() -> transcribeAndSend(audio, true));
					}
				}
			}
		} finally {
			line.close();
		}
	}

	private static double rms(byte[] b, int n) {
		double sum = 0;
		int samples = n / 2;
		for (int i = 0; i + 1 < n; i += 2) {
			int v = (short) ((b[i + 1] << 8) | (b[i] & 0xFF));
			sum += (double) v * v;
		}
		return Math.sqrt(sum / Math.max(1, samples));
	}
	private static volatile ByteArrayOutputStream recording;

	private static Thread daemon(Runnable r, String name) {
		Thread t = new Thread(r, name);
		t.setDaemon(true);
		return t;
	}

	// ---------------- she speaks ----------------

	private static final String[] VOICES = {"noa", "maya", "tamar", "shira", "yael", "lily", "sara", "emma"};
	private static final Path VOICE_FILE = HOME.resolve("voice.txt");
	private static final Path PYTHON = HOME.resolve("BlueTTS/.venv/bin/python");
	private static final Path TTS_SERVER = HOME.resolve("giant_tts_server.py");
	private static volatile String voice = readVoice();
	private static Process tts;                 // the human-voice server (only used on the SPEAKER thread)
	private static java.io.BufferedWriter ttsIn;
	private static java.io.BufferedReader ttsOut;
	private static boolean ttsBroken;
	private static volatile Process playing;    // what is coming out of the speakers right now
	private static volatile long speechSeq;

	private static String readVoice() {
		try {
			String v = Files.readString(HOME.resolve("voice.txt")).trim();
			for (String x : VOICES) if (x.equals(v)) return v;
		} catch (IOException ignored) {
		}
		return "noa";
	}

	/** "[voice:maya]" picks a voice, "[voice:next]" goes to the next one. */
	public static void setVoice(String v) {
		if (v.equals("next")) {
			int i = java.util.Arrays.asList(VOICES).indexOf(voice);
			v = VOICES[(i + 1) % VOICES.length];
		}
		for (String x : VOICES) if (x.equals(v)) voice = v;
		try {
			Files.writeString(VOICE_FILE, voice);
		} catch (IOException ignored) {
		}
	}

	/** Smart mic (setting in the G menu, off by default): the open mic only sends sentences that start with "ענקית". */
	private static final Path SMART_FILE = HOME.resolve("smartmic.txt");
	public static volatile boolean smartMic = readSmart();

	private static boolean readSmart() {
		try {
			return Files.readString(HOME.resolve("smartmic.txt")).trim().equals("on");
		} catch (IOException e) {
			return false;
		}
	}

	public static void setSmartMic(boolean on) {
		smartMic = on;
		try {
			Files.createDirectories(HOME);
			Files.writeString(SMART_FILE, on ? "on" : "off");
		} catch (IOException ignored) {
		}
	}

	/** Tests turn the voice off (so they don't talk out loud on your computer). */
	public static volatile boolean muted;

	public static void speak(String text) {
		if (!MAC || muted) return;
		// drop emojis and symbols the voice would spell out
		String clean = text.replaceAll("[^\\p{L}\\p{N}\\s.,!?'\"-]", " ").replaceAll("\\s+", " ").trim();
		if (clean.isEmpty()) return;
		String say = clean.length() > 140 ? clean.substring(0, 140) : clean;
		long mySeq = ++speechSeq;
		long queuedAt = System.currentTimeMillis();
		SPEAKER.submit(() -> {
			// she talks about what's happening NOW: if newer lines came after this one and it's getting old, skip it
			if (mySeq != speechSeq && System.currentTimeMillis() - queuedAt > 1500) return;
			if (System.currentTimeMillis() - queuedAt > 6000) return;
			speaking = true;
			try {
				Path wav = humanVoice(say);
				if (wav != null) play(new ProcessBuilder("afplay", wav.toString()));
				else play(new ProcessBuilder("say", "-v", "Carmit", "-r", "185", say));
			} catch (Exception ignored) {
			} finally {
				speakingEnded = System.currentTimeMillis();
				speaking = false;
			}
		});
	}

	/** She sings one of her songs (recorded in her voice by tools/make_songs.py). */
	public static void sing(int song) {
		if (!MAC || muted) return;
		Path wav = HOME.resolve("songs").resolve(voice).resolve(song + ".wav");
		if (!Files.exists(wav)) wav = HOME.resolve("songs/noa").resolve(song + ".wav");
		if (!Files.exists(wav)) return;
		Process p = playing;
		if (p != null) p.destroy(); // stop talking - it's singing time
		Path file = wav;
		SPEAKER.submit(() -> {
			speaking = true;
			try {
				play(new ProcessBuilder("afplay", file.toString()));
			} catch (Exception ignored) {
			} finally {
				speakingEnded = System.currentTimeMillis();
				speaking = false;
			}
		});
	}

	private static void play(ProcessBuilder pb) throws Exception {
		Process p = pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		playing = p;
		p.waitFor();
		playing = null;
	}

	/** Makes a WAV with her human voice (BlueTTS), or null if it isn't installed / doesn't work. */
	private static Path humanVoice(String text) {
		if (ttsBroken || !Files.isExecutable(PYTHON) || !Files.exists(TTS_SERVER)) return null;
		// lines she already said are kept, so they come out instantly next time
		Path cached = HOME.resolve("voicecache").resolve(voice).resolve(Integer.toHexString(text.hashCode()) + "_" + text.length() + ".wav");
		if (Files.exists(cached)) return cached;
		Path made = synth(text);
		if (made == null) return null;
		try {
			Files.createDirectories(cached.getParent());
			Files.copy(made, cached, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			return cached;
		} catch (IOException e) {
			return made;
		}
	}

	private static Path synth(String text) {
		try {
			if (tts == null || !tts.isAlive()) {
				ProcessBuilder pb = new ProcessBuilder("/usr/bin/nice", "-n", "8", PYTHON.toString(), TTS_SERVER.toString())
						.redirectError(HOME.resolve("tts.log").toFile());
				pb.environment().put("ORT_NUM_THREADS", "3"); // leave the CPU for Minecraft
				tts = pb.start();
				ttsIn = new java.io.BufferedWriter(new java.io.OutputStreamWriter(tts.getOutputStream(), StandardCharsets.UTF_8));
				ttsOut = new java.io.BufferedReader(new java.io.InputStreamReader(tts.getInputStream(), StandardCharsets.UTF_8));
				String ready; // first start takes a few seconds; skip any other lines it prints
				do ready = ttsOut.readLine(); while (ready != null && !ready.startsWith("READY"));
				if (ready == null) throw new IOException("voice server didn't start");
				Runtime.getRuntime().addShutdownHook(new Thread(() -> tts.destroy()));
			}
			ttsIn.write(voice + "\t" + text.replace('\n', ' ') + "\n");
			ttsIn.flush();
			String line;
			do line = ttsOut.readLine(); while (line != null && !line.startsWith("/") && !line.startsWith("ERR"));
			if (line == null || line.startsWith("ERR")) return null;
			return Path.of(line.trim());
		} catch (Exception e) {
			LOG.warn("human voice failed, using Carmit: {}", e.toString());
			if (tts != null) tts.destroy();
			tts = null;
			ttsBroken = true;
			return null;
		}
	}

	// ---------------- she hears ----------------

	private static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);

	public static void startListening() {
		if (mic != null) return;
		try {
			Mic line = openMic();
			mic = line;
			recording = new ByteArrayOutputStream();
			Thread t = daemon(() -> {
				byte[] buf = new byte[3200];
				while (mic == line) {
					int n;
					try {
						n = line.read(buf, 0, buf.length);
					} catch (IOException e) {
						break;
					}
					if (n < 0) break;
					if (n > 0) recording.write(buf, 0, n);
				}
			}, "giant-mic");
			t.start();
			overlay("🎤 הענקית מקשיבה... (תעזוב את המקש כשסיימת)");
		} catch (Exception e) {
			local("🎤 לא הצלחתי לפתוח את המיקרופון: " + e.getMessage());
		}
	}

	public static void stopListening() {
		Mic line = mic;
		if (line == null) return;
		mic = null;
		line.close();
		byte[] audio = recording.toByteArray();
		if (audio.length < 16000) { // less than half a second
			overlay("");
			return;
		}
		overlay("🤔 מבינה מה אמרת...");
		EARS.submit(() -> transcribeAndSend(audio, false));
	}

	private static int peak(byte[] b) {
		int p = 0;
		for (int i = 0; i + 1 < b.length; i += 2) p = Math.max(p, Math.abs((short) ((b[i + 1] << 8) | (b[i] & 0xFF))));
		return p;
	}

	/** Makes quiet microphones louder so whisper hears every word. */
	private static byte[] louder(byte[] b, int peak) {
		double gain = Math.min(30.0, 26000.0 / Math.max(1, peak));
		if (gain <= 1.2) return b;
		byte[] out = new byte[b.length];
		for (int i = 0; i + 1 < b.length; i += 2) {
			int v = (int) Math.round((short) ((b[i + 1] << 8) | (b[i] & 0xFF)) * gain);
			v = Math.max(-32768, Math.min(32767, v));
			out[i] = (byte) v;
			out[i + 1] = (byte) (v >> 8);
		}
		return out;
	}

	private static volatile boolean warnedBlocked;

	/** needName = open mic: only send it if you said "ענקית" (so talking to people in the room isn't sent). */
	private static void transcribeAndSend(byte[] raw, boolean needName) {
		int peak = peak(raw);
		LOG.info("voice: {} bytes, peak {}", raw.length, peak);
		if (peak < 40) {
			// complete silence = macOS gives Minecraft an empty microphone (no permission)
			if (!warnedBlocked) {
				warnedBlocked = true;
				openMic = false;
				local("🎤 המחשב חוסם את המיקרופון למיינקראפט (מגיע רק שקט).");
				local("👉 סגור את מיינקראפט, ופתח מחדש עם \"מיינקראפט עם מיקרופון\" שבתיקיית ליאור. כשהמחשב שואל אם לתת ל-Terminal גישה למיקרופון - לחץ אישור/OK.");
				local("👉 אם לא שאל: הגדרות מערכת ← פרטיות ואבטחה ← מיקרופון ← להדליק את Terminal.");
			} else {
				overlay("🎤 המיקרופון חסום - ראה הודעה בצ'אט");
			}
			return;
		}
		byte[] audio = louder(raw, peak);
		String bin = WHISPER_BINS.stream().filter(p -> new File(p).canExecute()).findFirst().orElse(null);
		Path model = findModel();
		if (bin == null || model == null) {
			local("🎤 כדי שהענקית תשמע אותך צריך להתקין whisper (ראה README של המוד).");
			return;
		}
		try {
			Path wav = Files.createTempFile("giant-voice", ".wav");
			try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(audio), FORMAT, audio.length / FORMAT.getFrameSize())) {
				AudioSystem.write(in, AudioFileFormat.Type.WAVE, wav.toFile());
			}
			Process p = new ProcessBuilder(bin, "-m", model.toString(), "-l", "he", "-nt", "-np",
					"--prompt", "ענקית, תביאי לי, תרימי אותי, תיקחי אותי לכפר, אני תקוע, תשמרי עליי, תהרגי זומבים, עצרי, בואי",
					"-f", wav.toString())
					.redirectErrorStream(false).start();
			String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			p.waitFor();
			Files.deleteIfExists(wav);
			String text = out.replaceAll("\\[[^]]*]", " ").replaceAll("\\([^)]*\\)", " ").replaceAll("\\s+", " ").trim();
			LOG.info("voice heard: '{}'", text);
			if (needName && smartMic && !text.contains("ענק") && !text.toLowerCase().contains("giant")) {
				overlay("🤫 שמעתי \"" + (text.length() > 30 ? text.substring(0, 30) + "..." : text) + "\" - אבל לא אמרת \"ענקית\", אז לא שלחתי");
				return;
			}
			if (text.isEmpty() || isHallucination(text)) {
				overlay("🤷 לא שמעתי כלום");
				return;
			}
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				overlay("");
				if (mc.player != null) mc.player.connection.sendChat(text.length() > 250 ? text.substring(0, 250) : text);
			});
		} catch (IOException | InterruptedException e) {
			local("🎤 שגיאה בזיהוי דיבור: " + e.getMessage());
		}
	}

	/** Whisper sometimes "hears" these in silence or noise - ignore them. */
	private static boolean isHallucination(String text) {
		String t = text.replaceAll("[\\p{P}\\s]+", " ").trim();
		if (t.length() < 2) return true;
		for (String h : new String[] {"תודה רבה", "תודה שצפיתם", "תודה על הצפייה", "כתוביות", "תרגום", "מוזיקה", "Thank you", "Thanks for watching"})
			if (t.equalsIgnoreCase(h) || t.startsWith("כתוביות")) return true;
		return false;
	}

	private static Path findModel() {
		try (var files = Files.list(HOME)) {
			return files.filter(f -> f.getFileName().toString().endsWith(".bin")).findFirst().orElse(null);
		} catch (IOException e) {
			return null;
		}
	}

	private static void overlay(String msg) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> { if (mc.player != null) mc.player.sendOverlayMessage(Component.literal(msg)); });
	}

	private static void local(String msg) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> { if (mc.player != null) mc.player.sendSystemMessage(Component.literal(msg)); });
	}
}
