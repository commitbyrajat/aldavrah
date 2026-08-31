package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.ExecutionEvent;

public interface ExecutionEventPublisher {
    void publish(ExecutionEvent event);
}
