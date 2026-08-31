package io.aldavrah.orchestrator.core;

public interface InvocationService {
    InvocationResult invokeAgent(AgentInvocation invocation);

    InvocationResult invokeRag(RagInvocation invocation);

    InvocationResult invokeWorkflow(WorkflowInvocation invocation);
}
