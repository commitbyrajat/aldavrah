package io.aldavrah.orchestrator.jobrunr;

import java.util.function.Consumer;

public final class WorkflowProcessingJob {
    private static volatile Consumer<String> processor;

    public WorkflowProcessingJob() {
    }

    public static void configure(Consumer<String> workflowProcessor) {
        processor = workflowProcessor;
    }

    public void process(String requestId) {
        Consumer<String> configured = processor;
        if (configured == null) {
            throw new IllegalStateException("WorkflowProcessingJob has not been configured");
        }
        configured.accept(requestId);
    }
}
