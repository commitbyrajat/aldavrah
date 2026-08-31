package io.aldavrah.orchestrator.model;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record ExecutionNode(
        UUID executionId,
        String nodeId,
        String jobrunrJobId,
        ExecutionNodeStatus status,
        Map<String, Object> input,
        Map<String, Object> output,
        int attempt,
        String traceId,
        String spanId,
        Instant startedAt,
        Instant completedAt,
        String errorType,
        String errorMessage
) {
    public ExecutionNode {
        executionId = Objects.requireNonNull(executionId, "executionId");
        nodeId = ModelPreconditions.requireText(nodeId, "nodeId");
        status = Objects.requireNonNull(status, "status");
        input = Map.copyOf(Objects.requireNonNullElse(input, Map.of()));
        output = Map.copyOf(Objects.requireNonNullElse(output, Map.of()));
        if (attempt < 0) {
            throw new IllegalArgumentException("attempt must not be negative");
        }
    }
}
