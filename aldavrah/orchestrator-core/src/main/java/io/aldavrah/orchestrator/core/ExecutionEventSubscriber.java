package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.ExecutionEvent;

@FunctionalInterface
public interface ExecutionEventSubscriber {
    void onEvent(ExecutionEvent event);
}
