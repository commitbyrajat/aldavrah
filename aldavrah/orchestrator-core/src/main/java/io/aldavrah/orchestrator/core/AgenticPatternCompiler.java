package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.AgenticPattern;

public interface AgenticPatternCompiler<T extends AgenticPatternDefinition> {
    AgenticPattern pattern();

    CompiledWorkflow compile(T definition);
}
