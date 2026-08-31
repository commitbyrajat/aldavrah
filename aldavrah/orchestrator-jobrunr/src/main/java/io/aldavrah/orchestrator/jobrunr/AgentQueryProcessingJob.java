package io.aldavrah.orchestrator.jobrunr;

import java.util.function.Consumer;

public final class AgentQueryProcessingJob {
    private static volatile Consumer<String> processor;

    public AgentQueryProcessingJob() {
    }

    public static void configure(Consumer<String> agentQueryProcessor) {
        processor = agentQueryProcessor;
    }

    public void process(String threadId) {
        Consumer<String> configured = processor;
        if (configured == null) {
            throw new IllegalStateException("AgentQueryProcessingJob has not been configured");
        }
        configured.accept(threadId);
    }
}
