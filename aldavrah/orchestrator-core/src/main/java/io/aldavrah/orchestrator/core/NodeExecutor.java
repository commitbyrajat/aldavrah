package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.ExecutionContext;
import io.aldavrah.orchestrator.model.NodeDefinition;
import io.aldavrah.orchestrator.model.NodeType;

public interface NodeExecutor {
    NodeType type();

    NodeResult execute(ExecutionContext context, NodeDefinition node) throws Exception;
}
