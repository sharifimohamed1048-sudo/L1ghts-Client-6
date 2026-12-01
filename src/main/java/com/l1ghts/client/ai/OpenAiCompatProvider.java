package com.l1ghts.client.ai;

import com.l1ghts.client.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Anbindung an jede OpenAI-kompatible /chat/completions-API. Der API-Key wird nur zur Laufzeit ueber einen Supplier geholt. */
public final class OpenAiCompatProvider implements LlmProvider {
	private final Supplier<String> baseUrl;
	private final Supplier<String> model;
	private final Supplier<String> apiKey;
	private final Supplier<Integer> timeoutSeconds;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	public OpenAiCompatProvider(Supplier<String> baseUrl, Supplier<String> model, Supplier<String> apiKey, Supplier<Integer> timeoutSeconds) {
		this.baseUrl = baseUrl;
		this.model = model;
		this.apiKey = apiKey;
		this.timeoutSeconds = timeoutSeconds;
	}

	@Override
	public boolean isConfigured() {
		String u = baseUrl.get(), m = model.get();
		return u != null && !u.isBlank() && m != null && !m.isBlank();
	}

	@Override
	public String describe() {
		return isConfigured() ? model.get() + " @ " + baseUrl.get() : "nicht konfiguriert";
	}

	@Override
	public LlmResponse chat(List<ChatMessage> messages, List<ToolSpec> tools) throws IOException {
		if (!isConfigured()) throw new IOException("Kein Modell konfiguriert (Settings: llmBaseUrl, llmModel).");
		List<Object> msgs = new ArrayList<>();
		for (ChatMessage m : messages) {
			Map<String, Object> o = Json.obj("role", m.role());
			if (m.content() != null) o.put("content", m.content());
			if (m.toolCallId() != null) o.put("tool_call_id", m.toolCallId());
			if (m.toolCalls() != null && !m.toolCalls().isEmpty()) {
				List<Object> calls = new ArrayList<>();
				for (ToolCall c : m.toolCalls()) {
					calls.add(Json.obj("id", c.id(), "type", "function", "function", Json.obj("name", c.name(), "arguments", c.argumentsJson())));
				}
				o.put("tool_calls", calls);
				if (m.content() == null) o.put("content", "");
			}
			msgs.add(o);
		}
		Map<String, Object> body = Json.obj("model", model.get(), "messages", msgs, "temperature", 0.2);
		if (tools != null && !tools.isEmpty()) {
			List<Object> ts = new ArrayList<>();
			for (ToolSpec t : tools) {
				ts.add(Json.obj("type", "function", "function", Json.obj("name", t.name(), "description", t.description(), "parameters", t.parameters())));
			}
			body.put("tools", ts);
		}
		String base = baseUrl.get().replaceAll("/+$", "");
		HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(base + "/chat/completions"))
			.timeout(Duration.ofSeconds(Math.max(10, timeoutSeconds.get())))
			.header("Content-Type", "application/json");
		String key = apiKey.get();
		if (key != null && !key.isBlank()) rb.header("Authorization", "Bearer " + key);
		HttpResponse<String> resp;
		try {
			resp = http.send(rb.POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build(), HttpResponse.BodyHandlers.ofString());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Abgebrochen");
		}
		if (resp.statusCode() / 100 != 2) {
			String b = resp.body();
			throw new IOException("Modell-API Fehler " + resp.statusCode() + ": " + (b.length() > 300 ? b.substring(0, 300) : b));
		}
		return parse(resp.body());
	}

	public static LlmResponse parse(String json) throws IOException {
		try {
			Map<String, Object> root = Json.parseObject(json);
			List<Object> choices = Json.list(root.get("choices"));
			if (choices == null || choices.isEmpty()) throw new IOException("Antwort ohne 'choices'");
			Map<String, Object> msg = Json.map(Json.map(choices.get(0)).get("message"));
			String text = Json.str(msg, "content", "");
			List<ToolCall> calls = new ArrayList<>();
			List<Object> tcs = Json.list(msg.get("tool_calls"));
			if (tcs != null) {
				for (Object o : tcs) {
					Map<String, Object> tc = Json.map(o);
					Map<String, Object> fn = Json.map(tc.get("function"));
					calls.add(new ToolCall(Json.str(tc, "id", "call_" + calls.size()), Json.str(fn, "name", ""), Json.str(fn, "arguments", "{}")));
				}
			}
			return new LlmResponse(text, calls);
		} catch (IllegalArgumentException e) {
			throw new IOException("Ungueltige Modell-Antwort: " + e.getMessage());
		}
	}
}
