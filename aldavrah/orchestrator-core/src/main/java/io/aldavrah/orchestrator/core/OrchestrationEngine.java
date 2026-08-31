package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.WorkflowDefinition;
import java.util.Map;
import java.util.UUID;

public interface OrchestrationEngine {
    UUID start(WorkflowDefinition workflow, Map<String, Object> input);

    void scheduleNext(UUID executionId, String completedNodeId, NodeResult result);

    void resume(UUID executionId);

    void cancel(UUID executionId);
}
