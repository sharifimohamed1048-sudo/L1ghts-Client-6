package com.l1ghts.client.ai;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Speicher fuer den API-Key. Reihenfolge: Umgebungsvariable L1GHTS_API_KEY (empfohlen, nie auf Platte),
 * sonst verschluesselte Datei (AES-256-GCM). Der Dateischluessel liegt in einer separaten, nur fuer den Benutzer
 * lesbaren Datei. Das schuetzt vor versehentlichem Teilen/Backup einzelner Dateien, NICHT vor Schadsoftware mit
 * Zugriff auf Ihr Benutzerkonto. Der Key steht nie im Quellcode oder in config.json.
 */
public final class SecretStore {
	public static final String ENV = "L1GHTS_API_KEY";
	private final Path keyFile;
	private final Path secretFile;
	private volatile String cached;

	public SecretStore(Path dir) {
		this.keyFile = dir.resolve(".master.key");
		this.secretFile = dir.resolve("api-key.enc");
	}

	public String get() {
		String env = System.getenv(ENV);
		if (env != null && !env.isBlank()) return env.trim();
		if (cached != null) return cached;
		try {
			if (!Files.exists(secretFile) || !Files.exists(keyFile)) return null;
			byte[] blob = Files.readAllBytes(secretFile);
			byte[] key = Files.readAllBytes(keyFile);
			if (blob.length < 13 || key.length != 32) return null;
			byte[] iv = Arrays.copyOfRange(blob, 0, 12);
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
			cached = new String(c.doFinal(blob, 12, blob.length - 12), StandardCharsets.UTF_8);
			return cached;
		} catch (IOException | GeneralSecurityException e) {
			return null;
		}
	}

	public boolean has() {
		String k = get();
		return k != null && !k.isBlank();
	}

	public boolean fromEnvironment() {
		String env = System.getenv(ENV);
		return env != null && !env.isBlank();
	}

	public void set(String apiKey) throws IOException {
		try {
			Files.createDirectories(keyFile.getParent());
			SecureRandom rnd = new SecureRandom();
			byte[] key;
			if (Files.exists(keyFile) && Files.size(keyFile) == 32) {
				key = Files.readAllBytes(keyFile);
			} else {
				key = new byte[32];
				rnd.nextBytes(key);
				write(keyFile, key);
			}
			byte[] iv = new byte[12];
			rnd.nextBytes(iv);
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
			byte[] enc = c.doFinal(apiKey.trim().getBytes(StandardCharsets.UTF_8));
			byte[] blob = new byte[iv.length + enc.length];
			System.arraycopy(iv, 0, blob, 0, iv.length);
			System.arraycopy(enc, 0, blob, iv.length, enc.length);
			write(secretFile, blob);
			cached = apiKey.trim();
		} catch (GeneralSecurityException e) {
			throw new IOException("Verschluesselung fehlgeschlagen", e);
		}
	}

	public void clear() throws IOException {
		cached = null;
		Files.deleteIfExists(secretFile);
	}

	private static void write(Path p, byte[] data) throws IOException {
		Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
		Files.write(tmp, data);
		try {
			Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------"));
		} catch (UnsupportedOperationException | IOException ignored) {
			// z.B. Windows: Berechtigungen des Benutzerprofils gelten
		}
		Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
	}
}
