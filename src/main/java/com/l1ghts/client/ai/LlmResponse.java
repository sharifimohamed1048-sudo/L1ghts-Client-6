package com.l1ghts.client.ai;

import java.util.List;

public record LlmResponse(String text, List<ToolCall> toolCalls) {
	public boolean wantsTools() {
		return toolCalls != null && !toolCalls.isEmpty();
	}
}
