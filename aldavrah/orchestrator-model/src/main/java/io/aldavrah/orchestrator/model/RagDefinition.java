package io.aldavrah.orchestrator.model;

import java.util.Map;
import java.util.Objects;

public record RagDefinition(
        String id,
        Map<String, Object> queryTransformer,
        Map<String, Object> retrievers,
        Map<String, Object> fusion,
        Map<String, Object> reranker
) {
    public RagDefinition {
        id = ModelPreconditions.requireText(id, "id");
        queryTransformer = Map.copyOf(Objects.requireNonNullElse(queryTransformer, Map.of()));
        retrievers = Map.copyOf(Objects.requireNonNullElse(retrievers, Map.of()));
        fusion = Map.copyOf(Objects.requireNonNullElse(fusion, Map.of()));
        reranker = Map.copyOf(Objects.requireNonNullElse(reranker, Map.of()));
    }
}
