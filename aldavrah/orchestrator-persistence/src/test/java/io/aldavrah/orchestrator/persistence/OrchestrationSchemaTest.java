package io.aldavrah.orchestrator.persistence;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OrchestrationSchemaTest {
    @Test
    void includesApplicationStateTables() {
        assertTrue(OrchestrationSchema.WORKFLOW_TABLES.contains("execution_node"));
        assertTrue(OrchestrationSchema.WORKFLOW_TABLES.contains("a2a_task"));
    }

    @Test
    void excludesJobRunrTablesFromWorkflowSchema() {
        assertFalse(OrchestrationSchema.WORKFLOW_TABLES.contains("jobrunr_jobs"));
        assertFalse(OrchestrationSchema.WORKFLOW_TABLES.contains("jobrunr_recurring_jobs"));
    }
}
