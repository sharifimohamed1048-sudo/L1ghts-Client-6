package com.l1ghts.client.analysis;

import com.l1ghts.client.model.Recipe;
import com.l1ghts.client.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rezeptsammlung. Quelle 1: mitgelieferte recipes.json (haeufige Vanilla-Craftingrezepte, Tags wie "planks"
 * sind durch ein typisches Item ersetzt). Quelle 2: optionale Datei config/l1ghts/recipes_custom.json
 * mit demselben Format (z.B. Schmelz-Rezepte oder Server-spezifische Rezepte).
 * Format: [{"out":"minecraft:tnt","n":1,"in":{"minecraft:gunpowder":5,"minecraft:sand":4},"station":"crafting"}]
 */
public final class RecipeBook {
	private final List<Recipe> recipes = new ArrayList<>();
	private final Map<String, List<Recipe>> byOut = new HashMap<>();
	private final Map<String, List<Recipe>> byIn = new HashMap<>();

	public static RecipeBook load(Path customFile) {
		RecipeBook b = new RecipeBook();
		try (InputStream in = RecipeBook.class.getResourceAsStream("/assets/l1ghts/recipes.json")) {
			if (in != null) b.addAll(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (IOException | RuntimeException e) {
			System.err.println("[L1ghts] Mitgelieferte Rezepte konnten nicht geladen werden: " + e.getMessage());
		}
		try {
			if (customFile != null && Files.exists(customFile)) b.addAll(Files.readString(customFile, StandardCharsets.UTF_8));
		} catch (IOException | RuntimeException e) {
			System.err.println("[L1ghts] recipes_custom.json ungueltig: " + e.getMessage());
		}
		return b;
	}

	public void addAll(String json) {
		for (Object o : Json.list(Json.parse(json))) {
			Map<String, Object> m = Json.map(o);
			Map<String, Object> in = Json.map(m.get("in"));
			Map<String, Integer> ing = new LinkedHashMap<>();
			for (var e : in.entrySet()) ing.put(e.getKey(), ((Number) e.getValue()).intValue());
			add(new Recipe(Json.str(m, "out", ""), (int) Json.num(m, "n", 1), ing, Json.str(m, "station", "crafting")));
		}
	}

	public void add(Recipe r) {
		if (r.out().isEmpty() || r.in().isEmpty() || r.outCount() < 1) return;
		recipes.add(r);
		byOut.computeIfAbsent(r.out(), k -> new ArrayList<>()).add(r);
		for (String i : r.in().keySet()) byIn.computeIfAbsent(i, k -> new ArrayList<>()).add(r);
	}

	public List<Recipe> all() {
		return recipes;
	}

	public List<Recipe> producing(String item) {
		return byOut.getOrDefault(item, List.of());
	}

	public List<Recipe> using(String item) {
		return byIn.getOrDefault(item, List.of());
	}

	public int size() {
		return recipes.size();
	}
}
