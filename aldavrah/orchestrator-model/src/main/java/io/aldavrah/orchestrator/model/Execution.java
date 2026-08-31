package io.aldavrah.orchestrator.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Execution(
        UUID id,
        UUID workflowId,
        int workflowVersion,
        ExecutionStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public Execution {
        id = Objects.requireNonNull(id, "id");
        workflowId = Objects.requireNonNull(workflowId, "workflowId");
        if (workflowVersion < 1) {
            throw new IllegalArgumentException("workflowVersion must be positive");
        }
        status = Objects.requireNonNull(status, "status");
        createdAt = Objects.requireNonNull(createdAt, "createdAt");
        updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    }
}
