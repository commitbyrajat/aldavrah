package io.aldavrah.orchestrator.model;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record ExecutionContext(
        UUID executionId,
        WorkflowDefinition workflow,
        Map<String, Object> variables
) {
    public ExecutionContext {
        executionId = Objects.requireNonNull(executionId, "executionId");
        workflow = Objects.requireNonNull(workflow, "workflow");
        variables = Map.copyOf(Objects.requireNonNullElse(variables, Map.of()));
    }
}
