package io.aldavrah.orchestrator.core;

import java.util.Map;
import java.util.Objects;

public record WorkflowInvocation(String workflowName, int version, Map<String, Object> input, InvocationMode mode) {
    public WorkflowInvocation {
        if (workflowName == null || workflowName.isBlank()) {
            throw new IllegalArgumentException("workflowName must not be blank");
        }
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        input = Map.copyOf(Objects.requireNonNullElse(input, Map.of()));
        mode = Objects.requireNonNullElse(mode, InvocationMode.ASYNC);
    }
}
