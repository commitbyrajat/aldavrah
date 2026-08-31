package io.aldavrah.orchestrator.mcp;

import java.util.Map;

public record AldavrahMcpToolCallResult(
        String toolName,
        Map<String, Object> arguments,
        String text,
        boolean error) {
}
