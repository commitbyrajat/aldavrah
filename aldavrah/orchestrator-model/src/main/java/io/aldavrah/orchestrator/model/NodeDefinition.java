package io.aldavrah.orchestrator.model;

import java.util.Map;
import java.util.Objects;

public record NodeDefinition(
        String id,
        NodeType type,
        String ref,
        Map<String, Object> config
) {
    public NodeDefinition {
        id = ModelPreconditions.requireText(id, "id");
        type = Objects.requireNonNull(type, "type");
        config = Map.copyOf(Objects.requireNonNullElse(config, Map.of()));
    }
}
