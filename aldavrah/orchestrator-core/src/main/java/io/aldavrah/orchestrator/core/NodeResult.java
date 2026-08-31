package io.aldavrah.orchestrator.core;

import java.util.Map;
import java.util.Objects;

public record NodeResult(
        boolean success,
        Map<String, Object> output,
        String errorType,
        String errorMessage,
        boolean retryable
) {
    public NodeResult {
        output = Map.copyOf(Objects.requireNonNullElse(output, Map.of()));
    }

    public static NodeResult success(Map<String, Object> output) {
        return new NodeResult(true, output, null, null, false);
    }

    public static NodeResult failure(String errorType, String errorMessage, boolean retryable) {
        return new NodeResult(false, Map.of(), errorType, errorMessage, retryable);
    }
}
