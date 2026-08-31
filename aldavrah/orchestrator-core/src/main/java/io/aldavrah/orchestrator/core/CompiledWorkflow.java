package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.WorkflowDefinition;
import java.util.Objects;

public record CompiledWorkflow(WorkflowDefinition workflow) {
    public CompiledWorkflow {
        workflow = Objects.requireNonNull(workflow, "workflow");
    }
}
