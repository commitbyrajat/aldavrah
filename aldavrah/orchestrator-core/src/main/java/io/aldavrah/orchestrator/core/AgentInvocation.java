package io.aldavrah.orchestrator.core;

import java.util.Map;
import java.util.Objects;

public record AgentInvocation(String agentId, Map<String, Object> input, InvocationMode mode) {
    public AgentInvocation {
        if (agentId == null || agentId.isBlank()) {
            throw new IllegalArgumentException("agentId must not be blank");
        }
        input = Map.copyOf(Objects.requireNonNullElse(input, Map.of()));
        mode = Objects.requireNonNullElse(mode, InvocationMode.ASYNC);
    }
}
