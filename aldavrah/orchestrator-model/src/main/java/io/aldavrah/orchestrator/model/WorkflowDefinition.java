package io.aldavrah.orchestrator.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record WorkflowDefinition(
        UUID id,
        String name,
        int version,
        AgenticPattern pattern,
        List<NodeDefinition> nodes,
        List<EdgeDefinition> edges,
        Map<String, Object> metadata
) {
    public WorkflowDefinition {
        id = Objects.requireNonNull(id, "id");
        name = ModelPreconditions.requireText(name, "name");
        if (version < 1) {
            throw new IllegalArgumentException("version must be positive");
        }
        pattern = Objects.requireNonNull(pattern, "pattern");
        nodes = List.copyOf(ModelPreconditions.requireNonEmpty(nodes, "nodes"));
        edges = List.copyOf(Objects.requireNonNullElse(edges, List.of()));
        metadata = Map.copyOf(Objects.requireNonNullElse(metadata, Map.of()));
    }
}
