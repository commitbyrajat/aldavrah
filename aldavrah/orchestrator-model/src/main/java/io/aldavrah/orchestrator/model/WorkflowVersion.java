package io.aldavrah.orchestrator.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record WorkflowVersion(
        UUID workflowId,
        String name,
        int version,
        WorkflowDefinition definition,
        Instant createdAt
) {
    public WorkflowVersion {
        workflowId = Objects.requireNonNull(workflowId, "workflowId");
        name = ModelPreconditions.requireText(name, "name");
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        definition = Objects.requireNonNull(definition, "definition");
        createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }
}
