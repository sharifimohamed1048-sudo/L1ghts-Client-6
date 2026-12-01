package com.l1ghts.client;

import com.l1ghts.client.ai.L1ghtsAgent;
import com.l1ghts.client.ai.OpenAiCompatProvider;
import com.l1ghts.client.ai.SecretStore;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/** Globale Dienste des Clients (einmal beim Start erzeugt). */
public final class L1ghts {
	public static final Logger LOG = LoggerFactory.getLogger("L1ghts");
	public static MarketService service;
	public static L1ghtsAgent agent;
	public static SecretStore secrets;
	public static Path dir;

	private L1ghts() {}

	public static void init() {
		dir = FabricLoader.getInstance().getConfigDir().resolve("l1ghts");
		service = new MarketService(dir);
		service.setLogger(LOG::warn);
		secrets = new SecretStore(dir);
		var cfg = service.cfg;
		agent = new L1ghtsAgent(service, new OpenAiCompatProvider(() -> cfg.llmBaseUrl, () -> cfg.llmModel, secrets::get, () -> cfg.llmTimeoutSeconds));
		service.async(() -> {
			service.db.prune(System.currentTimeMillis(), cfg.retentionDays);
			service.refreshNow();
		});
		LOG.info("L1ghts Client bereit. Daten: {} | Rezepte: {}", dir, service.recipes.size());
	}

	public static void shutdown() {
		if (service != null) service.close();
	}
}
