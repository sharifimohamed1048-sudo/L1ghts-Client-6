package com.l1ghts.client.model;

import java.util.Collection;
import java.util.Map;

/** Unveraenderlicher Marktzustand zu einem Zeitpunkt. */
public final class MarketSnapshot {
	public final long ts;
	private final Map<String, ItemMarket> items;

	public MarketSnapshot(long ts, Map<String, ItemMarket> items) {
		this.ts = ts;
		this.items = Map.copyOf(items);
	}

	public static MarketSnapshot empty() {
		return new MarketSnapshot(0, Map.of());
	}

	public ItemMarket get(String item) {
		return items.get(item);
	}

	public Collection<ItemMarket> all() {
		return items.values();
	}

	public int size() {
		return items.size();
	}
}
