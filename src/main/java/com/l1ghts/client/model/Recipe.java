package com.l1ghts.client.model;

import java.util.Map;

/** Crafting-Rezept: Zutaten (Item -> Menge) ergeben outCount Stueck von out. */
public record Recipe(String out, int outCount, Map<String, Integer> in, String station) {
}
