package io.aldavrah.orchestrator.persistence;

import java.util.List;

public final class OrchestrationSchema {
    public static final List<String> WORKFLOW_TABLES = List.of(
            "workflow_definition",
            "workflow_version",
            "execution",
            "execution_node",
            "execution_variable",
            "execution_event",
            "agent_definition",
            "agent_version",
            "rag_definition",
            "rag_version",
            "tool_definition",
            "human_task",
            "agent_message",
            "a2a_task"
    );

    public static final List<String> PATTERN_TABLES = List.of(
            "blackboard",
            "blackboard_entry",
            "blackboard_event",
            "bdi_state",
            "p2p_message"
    );

    private OrchestrationSchema() {
    }
}
