package com.l1ghts.client.capture;

import com.l1ghts.client.L1ghts;
import com.l1ghts.client.config.L1ghtsConfig;
import com.l1ghts.client.model.RawListing;
import com.l1ghts.client.model.ScanKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Liest ausschliesslich das, was der Spieler ohnehin auf dem Bildschirm sieht: Slots und Tooltip-Texte eines
 * vom Spieler selbst geoeffneten Container-Menues. Es werden keine Pakete veraendert, keine Menues automatisch
 * geoeffnet und keine Klicks ausgeloest. Das Lesen geschieht auf dem Client-Thread (nur Kopieren der Texte),
 * Parsing/Speichern auf dem Worker-Thread.
 */
public final class ContainerScanner {
	private int ticks = 0;
	private int lastHash = 0;
	private long lastSubmit = 0;

	private record RawSlot(int index, String itemId, String name, int count, List<String> lore, boolean special) {}

	public void tick(Minecraft mc) {
		L1ghtsConfig cfg = L1ghts.service.cfg;
		Screen s = mc.gui.screen();
		if (!(s instanceof AbstractContainerScreen<?> cs) || !cfg.captureEnabled) {
			lastHash = 0;
			return;
		}
		if (++ticks % Math.max(1, cfg.scanIntervalTicks) != 0) return;
		String title = cs.getTitle().getString();
		ScanKind kind = classify(title, cfg);
		if (kind == null) return;

		List<RawSlot> slots = readSlots(cs);
		int hash = Objects.hash(title, slots.stream().map(r -> r.itemId() + r.count() + r.lore()).toList());
		long now = System.currentTimeMillis();
		// Unveraenderte Ansicht nur alle 30 s erneut melden (haelt "zuletzt gesehen" aktuell)
		if (hash == lastHash && now - lastSubmit < 30_000) return;
		lastHash = hash;
		lastSubmit = now;

		final ScanKind k = kind;
		L1ghts.service.async(() -> {
			List<RawListing> parsed = parse(slots, cfg);
			if (!parsed.isEmpty()) L1ghts.service.submitScan(k, normalizeTitle(title), parsed);
		});
	}

	private static String normalizeTitle(String t) {
		return t.replaceAll("\\s+", " ").trim();
	}

	static ScanKind classify(String title, L1ghtsConfig cfg) {
		try {
			if (Pattern.compile(cfg.orderTitleRegex).matcher(title).find()) return ScanKind.ORDER;
			if (Pattern.compile(cfg.sellTitleRegex).matcher(title).find()) return ScanKind.SELL;
			if (Pattern.compile(cfg.ahTitleRegex).matcher(title).find()) return ScanKind.AUCTION;
		} catch (PatternSyntaxException e) {
			L1ghts.LOG.warn("Ungueltiger Titel-Regex: {}", e.getMessage());
		}
		return null;
	}

	/** Kopiert Item-ID, Name, Anzahl und Lore-Zeilen der Container-Slots (ohne Spielerinventar). */
	private static List<RawSlot> readSlots(AbstractContainerScreen<?> cs) {
		List<Slot> all = cs.getMenu().slots;
		int containerSlots = Math.max(0, all.size() - 36); // die letzten 36 Slots sind das Spielerinventar
		List<RawSlot> out = new ArrayList<>();
		for (int i = 0; i < containerSlots; i++) {
			ItemStack st = all.get(i).getItem();
			if (st.isEmpty()) continue;
			List<String> lore = new ArrayList<>();
			ItemLore il = st.get(DataComponents.LORE);
			if (il != null) for (Component c : il.lines()) lore.add(c.getString());
			boolean special = st.isEnchanted() || st.has(DataComponents.CUSTOM_NAME);
			out.add(new RawSlot(i, BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), st.getHoverName().getString(), st.getCount(), lore, special));
		}
		return out;
	}

	/** Wandelt Slots in Angebote um. Slots ohne erkennbaren Preis (Navigationspfeile, Rahmen) werden ignoriert. */
	static List<RawListing> parse(List<RawSlot> slots, L1ghtsConfig cfg) {
		Pattern price, time, seller;
		try {
			price = Pattern.compile(cfg.pricePattern);
			time = Pattern.compile(cfg.timePattern);
			seller = Pattern.compile(cfg.sellerPattern);
		} catch (PatternSyntaxException e) {
			L1ghts.LOG.warn("Ungueltiges Parser-Muster: {}", e.getMessage());
			return List.of();
		}
		List<RawListing> out = new ArrayList<>();
		for (RawSlot s : slots) {
			Double p = null;
			String sellerName = null;
			double remaining = Double.NaN;
			for (String line : s.lore()) {
				Matcher m = price.matcher(line);
				if (p == null && m.find()) {
					var v = com.l1ghts.client.util.Money.parse(m.group(1).trim());
					if (v != null) p = v.doubleValue();
				}
				Matcher sm = seller.matcher(line);
				if (sellerName == null && sm.find()) sellerName = sm.group(1);
				Matcher tm = time.matcher(line);
				if (Double.isNaN(remaining) && tm.find()) remaining = minutes(tm.group(1));
			}
			if (p == null || p <= 0) continue;
			out.add(new RawListing(s.itemId(), s.name(), Math.max(1, s.count()), p, sellerName, remaining, s.special()));
		}
		return out;
	}

	private static final Pattern DUR = Pattern.compile("(\\d+)\\s*([dhms])", Pattern.CASE_INSENSITIVE);

	/** "2d 4h 10m" -> Minuten; NaN, wenn nichts erkannt. */
	static double minutes(String text) {
		Matcher m = DUR.matcher(text);
		double total = 0;
		boolean any = false;
		while (m.find()) {
			any = true;
			double n = Double.parseDouble(m.group(1));
			switch (Character.toLowerCase(m.group(2).charAt(0))) {
				case 'd' -> total += n * 1440;
				case 'h' -> total += n * 60;
				case 'm' -> total += n;
				default -> total += n / 60;
			}
		}
		return any ? total : Double.NaN;
	}

	/** Exportiert das offene Menue als Textdatei, damit die Parser-Muster an HugoSMP angepasst werden koennen. */
	public void dump(Minecraft mc, Screen s) {
		if (!(s instanceof AbstractContainerScreen<?> cs)) return;
		String title = cs.getTitle().getString();
		List<RawSlot> slots = readSlots(cs);
		L1ghts.service.async(() -> {
			try {
				Path dir = L1ghts.dir.resolve("dumps");
				Files.createDirectories(dir);
				String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
				Path f = dir.resolve(stamp + ".txt");
				StringBuilder b = new StringBuilder();
				b.append("TITLE: ").append(title).append('\n');
				b.append("KIND: ").append(classify(title, L1ghts.service.cfg)).append('\n');
				b.append("SLOTS: ").append(slots.size()).append("\n\n");
				for (RawSlot r : slots) {
					b.append("[slot ").append(r.index()).append("] ").append(r.itemId()).append(" x").append(r.count()).append("  name=\"").append(r.name()).append("\"").append(r.special() ? "  (special)" : "").append('\n');
					for (String l : r.lore()) b.append("    | ").append(l).append('\n');
				}
				Files.writeString(f, b.toString(), StandardCharsets.UTF_8);
				mc.execute(() -> {
					if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[L1ghts] Menue exportiert: " + f.getFileName() + " (" + slots.size() + " Slots)"));
				});
			} catch (IOException e) {
				L1ghts.LOG.warn("Dump fehlgeschlagen: {}", e.toString());
			}
		});
	}
}
