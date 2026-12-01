package com.l1ghts.client;

import com.l1ghts.client.analysis.BudgetPlanner;
import com.l1ghts.client.analysis.InvestmentAnalyzer;
import com.l1ghts.client.analysis.MetaDiscovery;
import com.l1ghts.client.analysis.RecipeBook;
import com.l1ghts.client.analysis.Stats;
import com.l1ghts.client.config.L1ghtsConfig;
import com.l1ghts.client.model.MarketSnapshot;
import com.l1ghts.client.model.Opportunity;
import com.l1ghts.client.model.RawListing;
import com.l1ghts.client.model.ScanKind;
import com.l1ghts.client.storage.MarketDb;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Zentrale Fassade. Alle schweren Arbeiten (DB, Analyse) laufen auf einem eigenen Hintergrund-Thread,
 * damit der Minecraft-Render-Thread nie blockiert. Die UI liest nur die zuletzt berechneten, unveraenderlichen Ergebnisse.
 */
public final class MarketService implements AutoCloseable {
	public final Path dir;
	public final L1ghtsConfig cfg;
	public final MarketDb db;
	public final RecipeBook recipes;

	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "L1ghts-Worker");
		t.setDaemon(true);
		return t;
	});
	private volatile MarketSnapshot snapshot = MarketSnapshot.empty();
	private volatile List<Opportunity> opportunities = List.of();
	private volatile String lastError = "";
	private volatile long lastRefresh = 0;
	private final AtomicBoolean refreshQueued = new AtomicBoolean(false);
	private volatile Consumer<String> log = s -> System.out.println("[L1ghts] " + s);

	public MarketService(Path dir) {
		this.dir = dir;
		this.cfg = L1ghtsConfig.load(dir.resolve("config.json"));
		this.db = MarketDb.open(dir.resolve("market.db"));
		this.recipes = RecipeBook.load(dir.resolve("recipes_custom.json"));
	}

	/** Fuer Tests: In-Memory-DB mit gegebener Konfiguration. */
	public MarketService(L1ghtsConfig cfg, MarketDb db, RecipeBook recipes) {
		this.dir = null;
		this.cfg = cfg;
		this.db = db;
		this.recipes = recipes;
	}

	public void setLogger(Consumer<String> l) {
		this.log = l;
	}

	public MarketSnapshot snapshot() {
		return snapshot;
	}

	public List<Opportunity> opportunities() {
		return opportunities;
	}

	public String lastError() {
		return lastError;
	}

	public long lastRefresh() {
		return lastRefresh;
	}

	public void saveConfig() {
		if (dir == null) return;
		try {
			cfg.save(dir.resolve("config.json"));
		} catch (IOException e) {
			lastError = "Config konnte nicht gespeichert werden: " + e.getMessage();
		}
	}

	/** Uebergibt einen Scan an den Worker (nicht blockierend). */
	public void submitScan(ScanKind kind, String ctx, List<RawListing> listings) {
		long ts = System.currentTimeMillis();
		worker.execute(() -> {
			try {
				var r = db.recordScan(kind, ts, ctx, listings, cfg);
				if (r.newListings() > 0 || r.goneListings() > 0 || kind != ScanKind.AUCTION) requestRefresh();
			} catch (RuntimeException e) {
				lastError = "Scan: " + e.getMessage();
				log.accept(lastError);
			}
		});
	}

	/** Berechnet Snapshot und Rangliste neu (zusammengefasst, hoechstens eine ausstehende Anforderung). */
	public void requestRefresh() {
		if (!refreshQueued.compareAndSet(false, true)) return;
		worker.execute(() -> {
			refreshQueued.set(false);
			refreshNow();
		});
	}

	public synchronized void refreshNow() {
		refreshNowAt(System.currentTimeMillis());
	}

	/** Wie refreshNow, aber mit festem Zeitpunkt (Tests, Import alter Daten). */
	public synchronized void refreshNowAt(long now) {
		try {
			MarketSnapshot s = db.buildSnapshot(now, cfg);
			snapshot = s;
			opportunities = MetaDiscovery.find(s, recipes, cfg, cfg.budget, volatility(now));
			lastRefresh = now;
			lastError = "";
		} catch (RuntimeException e) {
			lastError = "Analyse: " + e.getMessage();
			log.accept(lastError);
		}
	}

	/** Preisschwankung in % aus der Historie der letzten 14 Tage (Cache je Berechnung). */
	public MetaDiscovery.VolatilitySource volatility(long now) {
		Map<String, Double> cache = new HashMap<>();
		return item -> cache.computeIfAbsent(item, k -> {
			var s = db.series(k, now - 14 * MarketDb.DAY, 3_600_000L);
			if (s.size() < InvestmentAnalyzer.MIN_POINTS) return Double.NaN;
			double[] p = s.stream().mapToDouble(MarketDb.Point::median).toArray();
			double m = Stats.mean(p), sd = Stats.std(p);
			return m > 0 && Stats.ok(sd) ? sd / m * 100 : Double.NaN;
		});
	}

	public List<Opportunity> findFor(double budget) {
		return MetaDiscovery.find(snapshot, recipes, cfg, budget, volatility(System.currentTimeMillis()));
	}

	public BudgetPlanner.Plan plan(double budget) {
		return BudgetPlanner.plan(findFor(budget), budget, cfg);
	}

	public InvestmentAnalyzer.Assessment assess(String item) {
		long now = System.currentTimeMillis();
		var series = db.series(item, now - 30 * MarketDb.DAY, 3_600_000L);
		return InvestmentAnalyzer.assess(item, snapshot.get(item), series);
	}

	public <T> Future<T> async(java.util.concurrent.Callable<T> c) {
		return worker.submit(c);
	}

	public void async(Runnable r) {
		worker.execute(r);
	}

	public List<String> knownItems() {
		return new ArrayList<>(snapshot.all().stream().map(m -> m.item()).toList());
	}

	@Override
	public void close() {
		worker.shutdown();
		try {
			worker.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS);
		} catch (InterruptedException ignored) {
			Thread.currentThread().interrupt();
		}
		db.close();
	}
}
