package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.NodeType;
import java.util.Optional;

public interface NodeExecutorRegistry {
    Optional<NodeExecutor> find(NodeType type);
}
