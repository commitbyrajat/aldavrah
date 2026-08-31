package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.ExecutionContext;
import io.aldavrah.orchestrator.model.WorkflowDefinition;
import java.util.Map;
import java.util.UUID;

public interface ExecutionContextFactory {
    ExecutionContext create(UUID executionId, WorkflowDefinition workflow, Map<String, Object> variables);
}
