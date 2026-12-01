package com.l1ghts.client.ai;

import java.util.Map;

/** Beschreibung einer Funktion, die die KI aufrufen darf (JSON-Schema fuer die Parameter). */
public record ToolSpec(String name, String description, Map<String, Object> parameters) {
}
