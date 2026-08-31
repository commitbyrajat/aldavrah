package io.aldavrah.orchestrator.model;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record AgentMessage(
        UUID messageId,
        UUID executionId,
        String conversationId,
        String fromAgent,
        String toAgent,
        UUID parentMessageId,
        int hop,
        Map<String, Object> content,
        Instant createdAt
) {
    public AgentMessage {
        messageId = Objects.requireNonNull(messageId, "messageId");
        executionId = Objects.requireNonNull(executionId, "executionId");
        conversationId = ModelPreconditions.requireText(conversationId, "conversationId");
        fromAgent = ModelPreconditions.requireText(fromAgent, "fromAgent");
        toAgent = ModelPreconditions.requireText(toAgent, "toAgent");
        if (hop < 0) {
            throw new IllegalArgumentException("hop must not be negative");
        }
        content = Map.copyOf(Objects.requireNonNullElse(content, Map.of()));
        createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }
}
