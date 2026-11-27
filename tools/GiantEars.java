import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.TargetDataLine;

/**
 * The giant's ears. macOS won't give Minecraft the microphone (its launcher never asks for permission),
 * so this tiny program - started from Terminal, which CAN ask - records the mic and streams it to the mod.
 *
 * Listens on 127.0.0.1:25601. A client sends "MIC\n" and then receives raw 16 kHz mono 16-bit audio
 * until it closes the connection.
 */
public class GiantEars {
	static final AudioFormat FORMAT = new AudioFormat(16000f, 16, 1, true, false);

	public static void main(String[] args) throws Exception {
		try (ServerSocket server = new ServerSocket(25601, 4, InetAddress.getLoopbackAddress())) {
			System.out.println("👂 האוזניים של הענקית מוכנות");
			// ask for the microphone right away, so macOS shows its permission question now
			try {
				TargetDataLine line = AudioSystem.getTargetDataLine(FORMAT);
				line.open(FORMAT);
				line.start();
				byte[] b = new byte[3200];
				line.read(b, 0, b.length);
				line.close();
			} catch (Exception e) {
				System.out.println("mic: " + e);
			}
			while (true) {
				Socket s = server.accept();
				Thread t = new Thread(() -> serve(s), "ears");
				t.setDaemon(true);
				t.start();
			}
		}
	}

	static void serve(Socket s) {
		try (s; InputStream in = s.getInputStream(); OutputStream out = s.getOutputStream()) {
			StringBuilder cmd = new StringBuilder();
			int c;
			while ((c = in.read()) != -1 && c != '\n') cmd.append((char) c);
			if (cmd.toString().trim().equals("PING")) {
				out.write("PONG\n".getBytes());
				return;
			}
			if (!cmd.toString().trim().equals("MIC")) return;
			TargetDataLine line = AudioSystem.getTargetDataLine(FORMAT);
			line.open(FORMAT);
			line.start();
			byte[] buf = new byte[3200];
			try {
				while (!s.isClosed()) {
					int n = line.read(buf, 0, buf.length);
					if (n > 0) out.write(buf, 0, n);
				}
			} finally {
				line.stop();
				line.close();
			}
		} catch (Exception ignored) {
			// the game hung up - that's fine
		}
	}
}
