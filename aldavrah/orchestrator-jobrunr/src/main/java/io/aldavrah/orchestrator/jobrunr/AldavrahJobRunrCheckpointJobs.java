package io.aldavrah.orchestrator.jobrunr;

public final class AldavrahJobRunrCheckpointJobs {
    private AldavrahJobRunrCheckpointJobs() {
    }

    public static void checkpoint(String workflowName) {
        if (workflowName == null || workflowName.isBlank()) {
            throw new IllegalArgumentException("workflowName must not be blank");
        }
    }
}
