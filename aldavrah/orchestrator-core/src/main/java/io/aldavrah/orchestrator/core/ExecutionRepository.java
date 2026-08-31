package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.Execution;
import io.aldavrah.orchestrator.model.ExecutionNode;
import java.util.Optional;
import java.util.UUID;

public interface ExecutionRepository {
    Execution save(Execution execution);

    ExecutionNode saveNode(ExecutionNode node);

    Optional<Execution> findExecution(UUID executionId);
}
