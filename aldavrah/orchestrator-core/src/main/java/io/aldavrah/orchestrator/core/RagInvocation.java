package io.aldavrah.orchestrator.core;

import java.util.Map;
import java.util.Objects;

public record RagInvocation(String ragId, Map<String, Object> input, InvocationMode mode) {
    public RagInvocation {
        if (ragId == null || ragId.isBlank()) {
            throw new IllegalArgumentException("ragId must not be blank");
        }
        input = Map.copyOf(Objects.requireNonNullElse(input, Map.of()));
        mode = Objects.requireNonNullElse(mode, InvocationMode.ASYNC);
    }
}
