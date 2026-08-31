package io.aldavrah.orchestrator.core;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record InvocationResult(UUID executionId, Map<String, Object> result, boolean complete) {
    public InvocationResult {
        executionId = Objects.requireNonNull(executionId, "executionId");
        result = Map.copyOf(Objects.requireNonNullElse(result, Map.of()));
    }
}
