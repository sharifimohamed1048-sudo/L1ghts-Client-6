package com.l1ghts.client.ai;

import java.io.IOException;
import java.util.List;

/**
 * Austauschbare Modell-Schnittstelle. Implementierungen: {@link OpenAiCompatProvider} (OpenAI-kompatible
 * Chat-Completions-API: OpenAI, Anthropic-Kompatibilitaetsendpunkt, Ollama, LM Studio, vLLM, ...).
 * Ein eigenes lokales Modell kann spaeter einfach als weitere Implementierung angebunden werden.
 */
public interface LlmProvider {
	boolean isConfigured();

	String describe();

	LlmResponse chat(List<ChatMessage> messages, List<ToolSpec> tools) throws IOException;
}
