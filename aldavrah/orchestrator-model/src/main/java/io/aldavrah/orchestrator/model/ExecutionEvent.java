package io.aldavrah.orchestrator.model;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record ExecutionEvent(
        UUID id,
        UUID executionId,
        String nodeId,
        ExecutionEventType type,
        Map<String, Object> payload,
        Instant occurredAt
) {
    public ExecutionEvent {
        id = Objects.requireNonNull(id, "id");
        executionId = Objects.requireNonNull(executionId, "executionId");
        type = Objects.requireNonNull(type, "type");
        payload = Map.copyOf(Objects.requireNonNullElse(payload, Map.of()));
        occurredAt = Objects.requireNonNull(occurredAt, "occurredAt");
    }
}
