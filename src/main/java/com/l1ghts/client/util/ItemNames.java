package com.l1ghts.client.util;

import java.text.Normalizer;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Lesbare Item-Namen und Aufloesung von Freitext (DE/EN) zu Item-IDs. */
public final class ItemNames {
	private static final Map<String, String> ALIASES = new HashMap<>();

	static {
		String[][] a = {
			{"drachenkopf", "dragon_head"}, {"drachenkoepfe", "dragon_head"}, {"dragon head", "dragon_head"},
			{"schiesspulver", "gunpowder"}, {"schiesspulver", "gunpowder"}, {"sprengpulver", "gunpowder"},
			{"diamant", "diamond"}, {"diamanten", "diamond"}, {"diamantblock", "diamond_block"},
			{"eisen", "iron_ingot"}, {"eisenbarren", "iron_ingot"}, {"eisenblock", "iron_block"},
			{"gold", "gold_ingot"}, {"goldbarren", "gold_ingot"}, {"goldblock", "gold_block"},
			{"smaragd", "emerald"}, {"smaragde", "emerald"}, {"smaragdblock", "emerald_block"},
			{"netherit", "netherite_ingot"}, {"netheritbarren", "netherite_ingot"}, {"netheritschrott", "netherite_scrap"},
			{"kohle", "coal"}, {"lapis", "lapis_lazuli"}, {"redstone", "redstone"},
			{"enderperle", "ender_pearl"}, {"enderperlen", "ender_pearl"}, {"netherstern", "nether_star"},
			{"leuchtfeuer", "beacon"}, {"totem", "totem_of_undying"}, {"unsterblichkeitstotem", "totem_of_undying"},
			{"goldener apfel", "golden_apple"}, {"goldapfel", "golden_apple"},
			{"verzauberter goldener apfel", "enchanted_golden_apple"}, {"notch apfel", "enchanted_golden_apple"},
			{"schulkerkiste", "shulker_box"}, {"schulkerschale", "shulker_shell"}, {"trichter", "hopper"},
			{"kolben", "piston"}, {"haftkolben", "sticky_piston"}, {"beobachter", "observer"},
			{"schleimball", "slime_ball"}, {"schleimblock", "slime_block"}, {"leuchtstein", "glowstone"},
			{"blazerute", "blaze_rod"}, {"ghast traene", "ghast_tear"}, {"endkristall", "end_crystal"},
			{"amboss", "anvil"}, {"obsidian", "obsidian"}, {"sand", "sand"}, {"tnt", "tnt"}, {"elytra", "elytra"},
			{"enderauge", "ender_eye"}, {"enderkiste", "ender_chest"}, {"buch", "book"}, {"papier", "paper"},
			{"bücherregal", "bookshelf"}, {"buecherregal", "bookshelf"}, {"zaubertisch", "enchanting_table"},
		};
		for (String[] p : a) ALIASES.put(fold(p[0]), "minecraft:" + p[1]);
	}

	private ItemNames() {}

	public static String fold(String s) {
		String t = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
		return t.replace("ß", "ss").replace("ae", "ae").replaceAll("[^a-z0-9_: ]", " ").replaceAll("\\s+", " ").trim();
	}

	/** "minecraft:dragon_head" -> "Dragon Head" */
	public static String pretty(String id) {
		if (id == null) return "?";
		String n = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		if (n.equalsIgnoreCase("tnt")) return "TNT";
		StringBuilder b = new StringBuilder();
		for (String w : n.split("_")) {
			if (w.isEmpty()) continue;
			if (b.length() > 0) b.append(' ');
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
		}
		return b.toString();
	}

	/** Findet eine Item-ID zu freiem Text. Gibt null zurueck, wenn nichts eindeutig passt. */
	public static String resolve(String text, Collection<String> known) {
		if (text == null) return null;
		String t = fold(text);
		if (t.isEmpty()) return null;
		if (t.contains(":")) return t.replace(' ', '_');
		String id = t.replace(' ', '_');
		String alias = ALIASES.get(t);
		if (alias != null) return alias;
		for (String k : known) {
			String bare = k.substring(k.indexOf(':') + 1);
			if (bare.equals(id) || fold(pretty(k)).equals(t)) return k;
		}
		String best = null;
		for (String k : known) {
			String bare = k.substring(k.indexOf(':') + 1);
			if (bare.contains(id) || id.contains(bare)) {
				if (best == null || bare.length() < best.substring(best.indexOf(':') + 1).length()) best = k;
			}
		}
		return best != null ? best : (known.isEmpty() ? "minecraft:" + id : null);
	}

	/** Sucht in einem ganzen Satz nach bekannten Item-Namen/Aliasen (laengster Treffer gewinnt). */
	public static String findInSentence(String sentence, Collection<String> known) {
		String t = " " + fold(sentence) + " ";
		String best = null;
		int bestLen = 0;
		for (var e : ALIASES.entrySet()) {
			if (t.contains(" " + e.getKey() + " ") || t.contains(" " + e.getKey() + "n ") || t.contains(" " + e.getKey() + "s ") || t.contains(" " + e.getKey() + "e ")) {
				if (e.getKey().length() > bestLen) { best = e.getValue(); bestLen = e.getKey().length(); }
			}
		}
		for (String k : known) {
			String bare = k.substring(k.indexOf(':') + 1).replace('_', ' ');
			if (bare.length() >= 3 && t.contains(" " + bare + " ") && bare.length() > bestLen) { best = k; bestLen = bare.length(); }
		}
		return best;
	}
}
