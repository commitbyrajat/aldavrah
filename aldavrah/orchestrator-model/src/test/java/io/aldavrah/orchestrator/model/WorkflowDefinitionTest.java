package io.aldavrah.orchestrator.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkflowDefinitionTest {
    @Test
    void copiesMutableCollections() {
        List<NodeDefinition> nodes = new ArrayList<>();
        nodes.add(new NodeDefinition("research", NodeType.RAG, "wealth-research", Map.of()));

        WorkflowDefinition workflow = new WorkflowDefinition(
                UUID.randomUUID(),
                "wealth-analysis",
                1,
                AgenticPattern.WORKFLOW,
                nodes,
                List.of(),
                Map.of("owner", "test")
        );
        nodes.add(new NodeDefinition("risk", NodeType.AGENT, "risk-agent", Map.of()));

        assertEquals(1, workflow.nodes().size());
    }

    @Test
    void rejectsEmptyNodeList() {
        assertThrows(IllegalArgumentException.class, () -> new WorkflowDefinition(
                UUID.randomUUID(),
                "empty",
                1,
                AgenticPattern.WORKFLOW,
                List.of(),
                List.of(),
                Map.of()
        ));
    }
}
