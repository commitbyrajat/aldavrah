package io.aldavrah.orchestrator.model;

import java.util.Map;
import java.util.Objects;

public record ToolDefinition(
        String id,
        String type,
        Map<String, Object> config
) {
    public ToolDefinition {
        id = ModelPreconditions.requireText(id, "id");
        type = ModelPreconditions.requireText(type, "type");
        config = Map.copyOf(Objects.requireNonNullElse(config, Map.of()));
    }
}
