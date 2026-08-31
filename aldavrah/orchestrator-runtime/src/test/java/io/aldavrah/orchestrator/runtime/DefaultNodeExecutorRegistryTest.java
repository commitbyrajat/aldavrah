package io.aldavrah.orchestrator.runtime;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.aldavrah.orchestrator.core.NodeExecutor;
import io.aldavrah.orchestrator.core.NodeResult;
import io.aldavrah.orchestrator.model.ExecutionContext;
import io.aldavrah.orchestrator.model.NodeDefinition;
import io.aldavrah.orchestrator.model.NodeType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DefaultNodeExecutorRegistryTest {
    @Test
    void findsExecutorByNodeType() {
        NodeExecutor executor = executor(NodeType.AGENT);
        DefaultNodeExecutorRegistry registry = new DefaultNodeExecutorRegistry(List.of(executor));

        assertSame(executor, registry.find(NodeType.AGENT).orElseThrow());
    }

    @Test
    void rejectsDuplicateExecutors() {
        NodeExecutor first = executor(NodeType.RAG);
        NodeExecutor second = executor(NodeType.RAG);

        assertThrows(IllegalArgumentException.class, () -> new DefaultNodeExecutorRegistry(List.of(first, second)));
    }

    private static NodeExecutor executor(NodeType type) {
        return new NodeExecutor() {
            @Override
            public NodeType type() {
                return type;
            }

            @Override
            public NodeResult execute(ExecutionContext context, NodeDefinition node) {
                return NodeResult.success(Map.of());
            }
        };
    }
}
