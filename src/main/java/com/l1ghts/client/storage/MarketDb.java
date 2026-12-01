package com.l1ghts.client.storage;

import com.l1ghts.client.analysis.Stats;
import com.l1ghts.client.config.L1ghtsConfig;
import com.l1ghts.client.model.ItemMarket;
import com.l1ghts.client.model.MarketSnapshot;
import com.l1ghts.client.model.RawListing;
import com.l1ghts.client.model.RefKind;
import com.l1ghts.client.model.ScanKind;
import com.l1ghts.client.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lokale SQLite-Datenbank fuer Markt-Historie. Alle Zeiten in Epoch-Millisekunden.
 * Thread-sicher (synchronisiert); Aufrufer sollen ausserhalb des Render-Threads arbeiten.
 */
public final class MarketDb implements AutoCloseable {
	public static final long DAY = 86_400_000L;

	private final Connection c;

	public record ScanResult(int listings, int newListings, int goneListings, int soldInferred, boolean sameView) {}

	public record Point(long ts, double median, double min, int listings, long units) {}

	public record Counts(long scans, long activeListings, long observations, long items, long firstScanTs, long lastScanTs) {}

	private MarketDb(Connection c) {
		this.c = c;
	}

	public static MarketDb open(Path file) {
		try {
			Class.forName("org.sqlite.JDBC");
			String url;
			if (file == null) {
				url = "jdbc:sqlite::memory:";
			} else {
				Files.createDirectories(file.toAbsolutePath().getParent());
				url = "jdbc:sqlite:" + file.toAbsolutePath();
			}
			Connection conn = DriverManager.getConnection(url);
			MarketDb db = new MarketDb(conn);
			db.init();
			return db;
		} catch (ClassNotFoundException | SQLException | IOException e) {
			throw new IllegalStateException("Datenbank konnte nicht geoeffnet werden: " + e.getMessage(), e);
		}
	}

	private void init() throws SQLException {
		try (Statement s = c.createStatement()) {
			s.execute("PRAGMA journal_mode=WAL");
			s.execute("PRAGMA synchronous=NORMAL");
			s.execute("CREATE TABLE IF NOT EXISTS scans(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, kind TEXT NOT NULL, ctx TEXT NOT NULL, n INTEGER NOT NULL)");
			s.execute("CREATE TABLE IF NOT EXISTS listings(fp TEXT NOT NULL, ctx TEXT NOT NULL, item TEXT NOT NULL, display TEXT, cnt INTEGER NOT NULL, total REAL NOT NULL, unit REAL NOT NULL,"
				+ " seller TEXT, special INTEGER NOT NULL DEFAULT 0, first_seen INTEGER NOT NULL, last_seen INTEGER NOT NULL, miss INTEGER NOT NULL DEFAULT 0,"
				+ " active INTEGER NOT NULL DEFAULT 1, gone_ts INTEGER, last_remaining REAL, PRIMARY KEY(fp, ctx))");
			s.execute("CREATE INDEX IF NOT EXISTS idx_listings_item ON listings(item, active, last_seen)");
			s.execute("CREATE TABLE IF NOT EXISTS observations(ts INTEGER NOT NULL, item TEXT NOT NULL, n INTEGER NOT NULL, units INTEGER NOT NULL, min_unit REAL NOT NULL, median_unit REAL NOT NULL, avg_unit REAL NOT NULL, PRIMARY KEY(item, ts))");
			s.execute("CREATE TABLE IF NOT EXISTS events(ts INTEGER NOT NULL, item TEXT NOT NULL, type TEXT NOT NULL, unit REAL NOT NULL, cnt INTEGER NOT NULL)");
			s.execute("CREATE INDEX IF NOT EXISTS idx_events_item ON events(item, type, ts)");
			s.execute("CREATE TABLE IF NOT EXISTS refs(item TEXT NOT NULL, kind TEXT NOT NULL, ts INTEGER NOT NULL, unit REAL NOT NULL, PRIMARY KEY(item, kind, ts))");
		}
	}

	@Override
	public synchronized void close() {
		try {
			c.close();
		} catch (SQLException ignored) {
		}
	}

	// ------------------------------------------------------------------ Schreiben

	private static String fingerprint(RawListing l, int occurrence) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-1");
			String raw = l.itemId() + "|" + l.count() + "|" + l.totalPrice() + "|" + (l.seller() == null ? "" : l.seller()) + "|" + occurrence;
			byte[] h = md.digest(raw.getBytes(StandardCharsets.UTF_8));
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < 10; i++) b.append(String.format("%02x", h[i]));
			return b.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private record Existing(String fp, String item, int cnt, double unit, int miss, double lastRemaining) {}

	/**
	 * Speichert einen Scan. AUCTION-Scans werden mit dem Zustand desselben Kontexts verglichen
	 * (neue/verschwundene Angebote). Verschwinden gilt erst nach {@code missThreshold} aufeinanderfolgenden
	 * Scans derselben Ansicht und nur, wenn die Ansicht erkennbar dieselbe ist (>= 50% Ueberlappung).
	 * ORDER/SELL-Scans aktualisieren die Referenzpreise.
	 */
	public synchronized ScanResult recordScan(ScanKind kind, long ts, String ctx, List<RawListing> raw, L1ghtsConfig cfg) {
		try {
			c.setAutoCommit(false);
			try {
				ScanResult r = switch (kind) {
					case AUCTION -> recordAuction(ts, ctx, raw, cfg);
					case ORDER -> recordRefs(RefKind.ORDER_PAYOUT, ts, raw, cfg.orderPriceIsPerUnit, true);
					case SELL -> recordRefs(RefKind.NPC_SELL, ts, raw, cfg.sellPriceIsPerUnit, false);
				};
				try (PreparedStatement p = c.prepareStatement("INSERT INTO scans(ts,kind,ctx,n) VALUES(?,?,?,?)")) {
					p.setLong(1, ts);
					p.setString(2, kind.name());
					p.setString(3, ctx);
					p.setInt(4, raw.size());
					p.executeUpdate();
				}
				c.commit();
				return r;
			} catch (SQLException | RuntimeException e) {
				c.rollback();
				throw e;
			} finally {
				c.setAutoCommit(true);
			}
		} catch (SQLException e) {
			throw new IllegalStateException("Scan konnte nicht gespeichert werden: " + e.getMessage(), e);
		}
	}

	private ScanResult recordRefs(RefKind kind, long ts, List<RawListing> raw, boolean perUnit, boolean takeMax) throws SQLException {
		Map<String, Double> best = new HashMap<>();
		for (RawListing l : raw) {
			if (l.special() || l.count() <= 0) continue;
			double unit = perUnit ? l.totalPrice() : l.unitPrice();
			if (!Stats.ok(unit) || unit <= 0) continue;
			best.merge(l.itemId(), unit, (a, b) -> takeMax ? Math.max(a, b) : b);
		}
		int written = 0;
		for (var e : best.entrySet()) {
			Double last = latestRefValue(e.getKey(), kind, 0);
			Long lastTs = latestRefTs(e.getKey(), kind);
			boolean changed = last == null || Math.abs(last - e.getValue()) > 1e-9;
			boolean stale = lastTs == null || ts - lastTs > 30 * 60_000L;
			if (changed || stale) {
				try (PreparedStatement p = c.prepareStatement("INSERT OR REPLACE INTO refs(item,kind,ts,unit) VALUES(?,?,?,?)")) {
					p.setString(1, e.getKey());
					p.setString(2, kind.name());
					p.setLong(3, ts);
					p.setDouble(4, e.getValue());
					p.executeUpdate();
					written++;
				}
			}
		}
		return new ScanResult(raw.size(), written, 0, 0, true);
	}

	private ScanResult recordAuction(long ts, String ctx, List<RawListing> raw, L1ghtsConfig cfg) throws SQLException {
		// 1) aktuelle Fingerprints
		Map<String, RawListing> current = new LinkedHashMap<>();
		Map<String, Integer> occ = new HashMap<>();
		for (RawListing l : raw) {
			if (l.count() <= 0 || !Stats.ok(l.totalPrice()) || l.totalPrice() <= 0) continue;
			String base = l.itemId() + "|" + l.count() + "|" + l.totalPrice() + "|" + l.seller();
			int k = occ.merge(base, 1, Integer::sum) - 1;
			current.put(fingerprint(l, k), l);
		}
		// 2) bisher aktive Angebote dieses Kontexts
		Map<String, Existing> existing = new HashMap<>();
		try (PreparedStatement p = c.prepareStatement("SELECT fp,item,cnt,unit,miss,last_remaining FROM listings WHERE ctx=? AND active=1")) {
			p.setString(1, ctx);
			try (ResultSet rs = p.executeQuery()) {
				while (rs.next()) {
					existing.put(rs.getString(1), new Existing(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getDouble(4), rs.getInt(5), rs.getDouble(6)));
				}
			}
		}
		int overlap = 0;
		for (String fp : existing.keySet()) if (current.containsKey(fp)) overlap++;
		boolean sameView = !existing.isEmpty() && overlap * 2 >= existing.size();

		int added = 0, gone = 0, sold = 0;
		Set<String> touchedItems = new HashSet<>();
		// 3) einfuegen / aktualisieren
		for (var e : current.entrySet()) {
			RawListing l = e.getValue();
			touchedItems.add(l.itemId());
			Existing ex = existing.get(e.getKey());
			if (ex != null) {
				try (PreparedStatement p = c.prepareStatement("UPDATE listings SET last_seen=?, miss=0, last_remaining=? WHERE fp=? AND ctx=?")) {
					p.setLong(1, ts);
					p.setDouble(2, Double.isNaN(l.remainingMinutes()) ? -1 : l.remainingMinutes());
					p.setString(3, e.getKey());
					p.setString(4, ctx);
					p.executeUpdate();
				}
			} else {
				try (PreparedStatement p = c.prepareStatement("INSERT OR REPLACE INTO listings(fp,ctx,item,display,cnt,total,unit,seller,special,first_seen,last_seen,miss,active,last_remaining) VALUES(?,?,?,?,?,?,?,?,?,?,?,0,1,?)")) {
					p.setString(1, e.getKey());
					p.setString(2, ctx);
					p.setString(3, l.itemId());
					p.setString(4, l.displayName());
					p.setInt(5, l.count());
					p.setDouble(6, l.totalPrice());
					p.setDouble(7, l.unitPrice());
					p.setString(8, l.seller());
					p.setInt(9, l.special() ? 1 : 0);
					p.setLong(10, ts);
					p.setLong(11, ts);
					p.setDouble(12, Double.isNaN(l.remainingMinutes()) ? -1 : l.remainingMinutes());
					p.executeUpdate();
				}
				if (sameView) {
					added++;
					event(ts, l.itemId(), "NEW", l.unitPrice(), l.count());
				}
			}
		}
		// 4) verschwundene Angebote
		if (sameView) {
			for (Existing ex : existing.values()) {
				if (current.containsKey(ex.fp())) continue;
				touchedItems.add(ex.item());
				int miss = ex.miss() + 1;
				if (miss >= cfg.missThreshold) {
					try (PreparedStatement p = c.prepareStatement("UPDATE listings SET active=0, gone_ts=?, miss=? WHERE fp=? AND ctx=?")) {
						p.setLong(1, ts);
						p.setInt(2, miss);
						p.setString(3, ex.fp());
						p.setString(4, ctx);
						p.executeUpdate();
					}
					gone++;
					boolean expiredLikely = ex.lastRemaining() >= 0 && ex.lastRemaining() < cfg.minGoneRemainingMinutes;
					String type = expiredLikely ? "EXPIRED" : "GONE";
					if (!expiredLikely) sold++;
					event(ts, ex.item(), type, ex.unit(), ex.cnt());
				} else {
					try (PreparedStatement p = c.prepareStatement("UPDATE listings SET miss=? WHERE fp=? AND ctx=?")) {
						p.setInt(1, miss);
						p.setString(2, ex.fp());
						p.setString(3, ctx);
						p.executeUpdate();
					}
				}
			}
		}
		// 5) Beobachtungen aus dem gesamten aktiven Bestand (nicht nur dieser Seite)
		for (String item : touchedItems) writeObservation(item, ts, cfg);
		return new ScanResult(current.size(), added, gone, sold, sameView);
	}

	private void event(long ts, String item, String type, double unit, int cnt) throws SQLException {
		try (PreparedStatement p = c.prepareStatement("INSERT INTO events(ts,item,type,unit,cnt) VALUES(?,?,?,?,?)")) {
			p.setLong(1, ts);
			p.setString(2, item);
			p.setString(3, type);
			p.setDouble(4, unit);
			p.setInt(5, cnt);
			p.executeUpdate();
		}
	}

	private void writeObservation(String item, long ts, L1ghtsConfig cfg) throws SQLException {
		List<double[]> rows = activeRows(item, ts - cfg.maxDataAgeMinutes * 60_000L, cfg.includeSpecialItems);
		if (rows.isEmpty()) return;
		double[] units = rows.stream().mapToDouble(r -> r[0]).toArray();
		long totalUnits = 0;
		for (double[] r : rows) totalUnits += (long) r[1];
		double min = Double.MAX_VALUE;
		for (double u : units) min = Math.min(min, u);
		// Preis-Median gewichtet je Angebot (nicht je Stueck), robust gegen Riesenstapel
		double median = Stats.median(units), avg = Stats.mean(units);
		try (PreparedStatement p = c.prepareStatement("INSERT OR REPLACE INTO observations(ts,item,n,units,min_unit,median_unit,avg_unit) VALUES(?,?,?,?,?,?,?)")) {
			p.setLong(1, ts);
			p.setString(2, item);
			p.setInt(3, rows.size());
			p.setLong(4, totalUnits);
			p.setDouble(5, min);
			p.setDouble(6, median);
			p.setDouble(7, avg);
			p.executeUpdate();
		}
	}

	/** Zeilen {unitPrice, count} aller aktiven Angebote eines Items, die seit minLastSeen gesehen wurden. */
	private List<double[]> activeRows(String item, long minLastSeen, boolean includeSpecial) throws SQLException {
		List<double[]> rows = new ArrayList<>();
		try (PreparedStatement p = c.prepareStatement("SELECT unit,cnt FROM listings WHERE item=? AND active=1 AND miss=0 AND last_seen>=?" + (includeSpecial ? "" : " AND special=0"))) {
			p.setString(1, item);
			p.setLong(2, minLastSeen);
			try (ResultSet rs = p.executeQuery()) {
				while (rs.next()) rows.add(new double[]{rs.getDouble(1), rs.getInt(2)});
			}
		}
		return rows;
	}

	public synchronized void recordRef(String item, RefKind kind, double unitPrice, long ts) {
		try (PreparedStatement p = c.prepareStatement("INSERT OR REPLACE INTO refs(item,kind,ts,unit) VALUES(?,?,?,?)")) {
			p.setString(1, item);
			p.setString(2, kind.name());
			p.setLong(3, ts);
			p.setDouble(4, unitPrice);
			p.executeUpdate();
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}

	// ------------------------------------------------------------------ Lesen

	private Double latestRefValue(String item, RefKind kind, long minTs) throws SQLException {
		try (PreparedStatement p = c.prepareStatement("SELECT unit FROM refs WHERE item=? AND kind=? AND ts>=? ORDER BY ts DESC LIMIT 1")) {
			p.setString(1, item);
			p.setString(2, kind.name());
			p.setLong(3, minTs);
			try (ResultSet rs = p.executeQuery()) {
				return rs.next() ? rs.getDouble(1) : null;
			}
		}
	}

	private Long latestRefTs(String item, RefKind kind) throws SQLException {
		try (PreparedStatement p = c.prepareStatement("SELECT ts FROM refs WHERE item=? AND kind=? ORDER BY ts DESC LIMIT 1")) {
			p.setString(1, item);
			p.setString(2, kind.name());
			try (ResultSet rs = p.executeQuery()) {
				return rs.next() ? rs.getLong(1) : null;
			}
		}
	}

	/** Baut den aktuellen Marktzustand. Nichts wird geschaetzt: fehlende Daten bleiben NaN. */
	public synchronized MarketSnapshot buildSnapshot(long now, L1ghtsConfig cfg) {
		try {
			Map<String, List<double[]>> byItem = new HashMap<>();
			Map<String, Long> lastSeen = new HashMap<>();
			long minSeen = now - cfg.maxDataAgeMinutes * 60_000L;
			try (PreparedStatement p = c.prepareStatement("SELECT item,unit,cnt,last_seen FROM listings WHERE active=1 AND miss=0 AND last_seen>=?" + (cfg.includeSpecialItems ? "" : " AND special=0"))) {
				p.setLong(1, minSeen);
				try (ResultSet rs = p.executeQuery()) {
					while (rs.next()) {
						byItem.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(new double[]{rs.getDouble(2), rs.getInt(3)});
						lastSeen.merge(rs.getString(1), rs.getLong(4), Math::max);
					}
				}
			}
			Set<String> all = new HashSet<>(byItem.keySet());
			Map<String, Double> npc = latestRefs(RefKind.NPC_SELL, now - 30 * DAY, all);
			Map<String, Double> ord = latestRefs(RefKind.ORDER_PAYOUT, now - Math.max(cfg.maxDataAgeMinutes, 360) * 60_000L, all);
			long first = firstScanTs();
			double trackedDays = first <= 0 ? 0 : Math.min(7.0, (now - first) / (double) DAY);
			Map<String, Double> soldUnits = soldUnitsByItem(now - 7 * DAY);
			Set<String> observed = observedItems(now - 7 * DAY);

			Map<String, ItemMarket> out = new HashMap<>();
			for (String item : all) {
				List<double[]> rows = byItem.get(item);
				int listings = 0;
				long units = 0, nearLow = 0;
				double low = Double.NaN, med = Double.NaN, avg = Double.NaN;
				if (rows != null && !rows.isEmpty()) {
					double[] u = rows.stream().mapToDouble(r -> r[0]).toArray();
					listings = rows.size();
					for (double[] r : rows) units += (long) r[1];
					low = Double.MAX_VALUE;
					for (double v : u) low = Math.min(low, v);
					med = Stats.median(u);
					avg = Stats.mean(u);
					for (double[] r : rows) if (r[0] <= low * 1.05) nearLow += (long) r[1];
				}
				double spd = Double.NaN;
				if (trackedDays >= 1.0 / 24 && observed.contains(item)) spd = soldUnits.getOrDefault(item, 0.0) / trackedDays;
				out.put(item, new ItemMarket(item, listings, units, low, med, avg,
					npc.getOrDefault(item, Double.NaN), ord.getOrDefault(item, Double.NaN),
					spd, trackedDays, lastSeen.getOrDefault(item, 0L), trackedDays >= 1.0, nearLow));
			}
			return new MarketSnapshot(now, out);
		} catch (SQLException e) {
			throw new IllegalStateException("Snapshot fehlgeschlagen: " + e.getMessage(), e);
		}
	}

	private Map<String, Double> latestRefs(RefKind kind, long minTs, Set<String> into) throws SQLException {
		Map<String, Double> m = new HashMap<>();
		try (PreparedStatement p = c.prepareStatement("SELECT item, unit FROM refs r WHERE kind=? AND ts>=? AND ts=(SELECT MAX(ts) FROM refs WHERE item=r.item AND kind=r.kind AND ts>=?)")) {
			p.setString(1, kind.name());
			p.setLong(2, minTs);
			p.setLong(3, minTs);
			try (ResultSet rs = p.executeQuery()) {
				while (rs.next()) {
					m.put(rs.getString(1), rs.getDouble(2));
					into.add(rs.getString(1));
				}
			}
		}
		return m;
	}

	private Map<String, Double> soldUnitsByItem(long since) throws SQLException {
		Map<String, Double> m = new HashMap<>();
		try (PreparedStatement p = c.prepareStatement("SELECT item, SUM(cnt) FROM events WHERE type='GONE' AND ts>=? GROUP BY item")) {
			p.setLong(1, since);
			try (ResultSet rs = p.executeQuery()) {
				while (rs.next()) m.put(rs.getString(1), rs.getDouble(2));
			}
		}
		return m;
	}

	private Set<String> observedItems(long since) throws SQLException {
		Set<String> s = new HashSet<>();
		try (PreparedStatement p = c.prepareStatement("SELECT DISTINCT item FROM observations WHERE ts>=?")) {
			p.setLong(1, since);
			try (ResultSet rs = p.executeQuery()) {
				while (rs.next()) s.add(rs.getString(1));
			}
		}
		return s;
	}

	public synchronized long firstScanTs() {
		try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT MIN(ts) FROM scans")) {
			return rs.next() ? rs.getLong(1) : 0;
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Preisverlauf, auf Zeitfenster der Laenge bucketMs verdichtet (Mittel der Mediane). */
	public synchronized List<Point> series(String item, long since, long bucketMs) {
		List<Point> out = new ArrayList<>();
		try (PreparedStatement p = c.prepareStatement("SELECT ts,median_unit,min_unit,n,units FROM observations WHERE item=? AND ts>=? ORDER BY ts")) {
			p.setString(1, item);
			p.setLong(2, since);
			try (ResultSet rs = p.executeQuery()) {
				long bucket = Long.MIN_VALUE;
				double sumMed = 0, sumMin = 0;
				int cnt = 0, lastN = 0;
				long lastUnits = 0, lastTs = 0;
				while (rs.next()) {
					long ts = rs.getLong(1);
					long b = bucketMs <= 0 ? ts : ts / bucketMs;
					if (b != bucket && cnt > 0) {
						out.add(new Point(lastTs, sumMed / cnt, sumMin / cnt, lastN, lastUnits));
						sumMed = 0;
						sumMin = 0;
						cnt = 0;
					}
					bucket = b;
					sumMed += rs.getDouble(2);
					sumMin += rs.getDouble(3);
					cnt++;
					lastN = rs.getInt(4);
					lastUnits = rs.getLong(5);
					lastTs = ts;
				}
				if (cnt > 0) out.add(new Point(lastTs, sumMed / cnt, sumMin / cnt, lastN, lastUnits));
			}
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
		return out;
	}

	public synchronized List<String> knownItems() {
		List<String> l = new ArrayList<>();
		try (Statement s = c.createStatement();
			 ResultSet rs = s.executeQuery("SELECT item FROM observations UNION SELECT item FROM refs UNION SELECT item FROM listings ORDER BY 1")) {
			while (rs.next()) l.add(rs.getString(1));
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
		return l;
	}

	public synchronized Counts counts() {
		try (Statement s = c.createStatement()) {
			long scans = one(s, "SELECT COUNT(*) FROM scans"), act = one(s, "SELECT COUNT(*) FROM listings WHERE active=1"),
				obs = one(s, "SELECT COUNT(*) FROM observations"), items = one(s, "SELECT COUNT(DISTINCT item) FROM observations"),
				first = one(s, "SELECT COALESCE(MIN(ts),0) FROM scans"), last = one(s, "SELECT COALESCE(MAX(ts),0) FROM scans");
			return new Counts(scans, act, obs, items, first, last);
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}

	private static long one(Statement s, String q) throws SQLException {
		try (ResultSet rs = s.executeQuery(q)) {
			return rs.next() ? rs.getLong(1) : 0;
		}
	}

	/** Geloeschte Daten aelter als retentionDays (Beobachtungen, Ereignisse, Referenzpreise, inaktive Angebote). */
	public synchronized void prune(long now, int retentionDays) {
		long cut = now - retentionDays * DAY;
		try (Statement s = c.createStatement()) {
			s.executeUpdate("DELETE FROM observations WHERE ts<" + cut);
			s.executeUpdate("DELETE FROM events WHERE ts<" + cut);
			s.executeUpdate("DELETE FROM refs WHERE ts<" + cut);
			s.executeUpdate("DELETE FROM listings WHERE active=0 AND COALESCE(gone_ts,last_seen)<" + cut);
			s.executeUpdate("DELETE FROM scans WHERE ts<" + cut);
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}

	// ------------------------------------------------------------------ Export / Import

	public synchronized void exportJson(Path file) throws IOException {
		try (Statement s = c.createStatement()) {
			Map<String, Object> root = new LinkedHashMap<>();
			root.put("format", "l1ghts-market-v1");
			root.put("observations", rows(s, "SELECT ts,item,n,units,min_unit,median_unit,avg_unit FROM observations ORDER BY ts"));
			root.put("events", rows(s, "SELECT ts,item,type,unit,cnt FROM events ORDER BY ts"));
			root.put("refs", rows(s, "SELECT item,kind,ts,unit FROM refs ORDER BY ts"));
			Files.createDirectories(file.toAbsolutePath().getParent());
			Files.writeString(file, Json.write(root), StandardCharsets.UTF_8);
		} catch (SQLException e) {
			throw new IOException(e);
		}
	}

	private static List<Object> rows(Statement s, String q) throws SQLException {
		List<Object> out = new ArrayList<>();
		try (ResultSet rs = s.executeQuery(q)) {
			int n = rs.getMetaData().getColumnCount();
			while (rs.next()) {
				List<Object> r = new ArrayList<>(n);
				for (int i = 1; i <= n; i++) {
					Object o = rs.getObject(i);
					r.add(o instanceof Number num ? (Object) num.doubleValue() : o);
				}
				out.add(r);
			}
		}
		return out;
	}

	/** Importiert Beobachtungen, Ereignisse und Referenzpreise (Duplikate werden ignoriert). Gibt die Zeilenzahl zurueck. */
	public synchronized int importJson(Path file) throws IOException {
		Map<String, Object> root = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
		if (!"l1ghts-market-v1".equals(root.get("format"))) throw new IOException("Unbekanntes Exportformat");
		int n = 0;
		try {
			c.setAutoCommit(false);
			try {
				for (Object o : Json.list(root.get("observations"))) {
					List<Object> r = Json.list(o);
					try (PreparedStatement p = c.prepareStatement("INSERT OR IGNORE INTO observations(ts,item,n,units,min_unit,median_unit,avg_unit) VALUES(?,?,?,?,?,?,?)")) {
						p.setLong(1, ((Number) r.get(0)).longValue());
						p.setString(2, (String) r.get(1));
						p.setInt(3, ((Number) r.get(2)).intValue());
						p.setLong(4, ((Number) r.get(3)).longValue());
						p.setDouble(5, ((Number) r.get(4)).doubleValue());
						p.setDouble(6, ((Number) r.get(5)).doubleValue());
						p.setDouble(7, ((Number) r.get(6)).doubleValue());
						n += p.executeUpdate();
					}
				}
				for (Object o : Json.list(root.get("events"))) {
					List<Object> r = Json.list(o);
					long ts = ((Number) r.get(0)).longValue();
					String item = (String) r.get(1), type = (String) r.get(2);
					boolean exists;
					try (PreparedStatement q = c.prepareStatement("SELECT 1 FROM events WHERE ts=? AND item=? AND type=? AND unit=? AND cnt=?")) {
						q.setLong(1, ts);
						q.setString(2, item);
						q.setString(3, type);
						q.setDouble(4, ((Number) r.get(3)).doubleValue());
						q.setInt(5, ((Number) r.get(4)).intValue());
						try (ResultSet rs = q.executeQuery()) {
							exists = rs.next();
						}
					}
					if (!exists) {
						event(ts, item, type, ((Number) r.get(3)).doubleValue(), ((Number) r.get(4)).intValue());
						n++;
					}
				}
				for (Object o : Json.list(root.get("refs"))) {
					List<Object> r = Json.list(o);
					try (PreparedStatement p = c.prepareStatement("INSERT OR IGNORE INTO refs(item,kind,ts,unit) VALUES(?,?,?,?)")) {
						p.setString(1, (String) r.get(0));
						p.setString(2, (String) r.get(1));
						p.setLong(3, ((Number) r.get(2)).longValue());
						p.setDouble(4, ((Number) r.get(3)).doubleValue());
						n += p.executeUpdate();
					}
				}
				c.commit();
			} catch (SQLException | RuntimeException e) {
				c.rollback();
				throw new IOException("Import fehlgeschlagen: " + e.getMessage(), e);
			} finally {
				c.setAutoCommit(true);
			}
		} catch (SQLException e) {
			throw new IOException(e);
		}
		return n;
	}
}
