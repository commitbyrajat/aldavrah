package io.aldavrah.orchestrator.runtime;

import io.aldavrah.orchestrator.core.NodeExecutor;
import io.aldavrah.orchestrator.core.NodeExecutorRegistry;
import io.aldavrah.orchestrator.model.NodeType;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class DefaultNodeExecutorRegistry implements NodeExecutorRegistry {
    private final Map<NodeType, NodeExecutor> executors;

    public DefaultNodeExecutorRegistry(Collection<NodeExecutor> executors) {
        Objects.requireNonNull(executors, "executors");
        EnumMap<NodeType, NodeExecutor> indexed = new EnumMap<>(NodeType.class);
        for (NodeExecutor executor : executors) {
            NodeExecutor previous = indexed.putIfAbsent(executor.type(), executor);
            if (previous != null) {
                throw new IllegalArgumentException("duplicate executor for " + executor.type());
            }
        }
        this.executors = Map.copyOf(indexed);
    }

    @Override
    public Optional<NodeExecutor> find(NodeType type) {
        return Optional.ofNullable(executors.get(type));
    }
}
