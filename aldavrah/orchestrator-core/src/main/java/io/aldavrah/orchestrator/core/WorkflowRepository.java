package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.WorkflowDefinition;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowRepository {
    WorkflowDefinition save(WorkflowDefinition workflow);

    Optional<WorkflowDefinition> find(UUID workflowId, int version);

    Optional<WorkflowDefinition> findByName(String name, int version);
}
