package com.l1ghts.client.ai;

import java.util.List;

/** role: system | user | assistant | tool. Bei assistant kann toolCalls gesetzt sein, bei tool toolCallId. */
public record ChatMessage(String role, String content, String toolCallId, List<ToolCall> toolCalls) {
	public static ChatMessage system(String c) { return new ChatMessage("system", c, null, null); }
	public static ChatMessage user(String c) { return new ChatMessage("user", c, null, null); }
	public static ChatMessage assistant(String c, List<ToolCall> calls) { return new ChatMessage("assistant", c, null, calls); }
	public static ChatMessage tool(String id, String c) { return new ChatMessage("tool", c, id, null); }
}
