package io.aldavrah.orchestrator.model;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record HumanTask(
        UUID id,
        UUID executionId,
        String nodeId,
        HumanTaskStatus status,
        Map<String, Object> input,
        Map<String, Object> result,
        Instant createdAt,
        Instant updatedAt
) {
    public HumanTask {
        id = Objects.requireNonNull(id, "id");
        executionId = Objects.requireNonNull(executionId, "executionId");
        nodeId = ModelPreconditions.requireText(nodeId, "nodeId");
        status = Objects.requireNonNull(status, "status");
        input = Map.copyOf(Objects.requireNonNullElse(input, Map.of()));
        result = Map.copyOf(Objects.requireNonNullElse(result, Map.of()));
        createdAt = Objects.requireNonNull(createdAt, "createdAt");
        updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    }
}
