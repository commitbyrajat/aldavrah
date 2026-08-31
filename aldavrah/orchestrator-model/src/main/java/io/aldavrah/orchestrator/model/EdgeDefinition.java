package io.aldavrah.orchestrator.model;

public record EdgeDefinition(
        String from,
        String to,
        String condition
) {
    public EdgeDefinition {
        from = ModelPreconditions.requireText(from, "from");
        to = ModelPreconditions.requireText(to, "to");
    }
}
