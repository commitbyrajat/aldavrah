package io.aldavrah.orchestrator.model;

import java.util.Map;
import java.util.Objects;

public record AgentDefinition(
        String id,
        String modelProvider,
        String modelName,
        String systemPrompt,
        Map<String, Object> config
) {
    public AgentDefinition {
        id = ModelPreconditions.requireText(id, "id");
        modelProvider = ModelPreconditions.requireText(modelProvider, "modelProvider");
        modelName = ModelPreconditions.requireText(modelName, "modelName");
        systemPrompt = Objects.requireNonNullElse(systemPrompt, "");
        config = Map.copyOf(Objects.requireNonNullElse(config, Map.of()));
    }
}
