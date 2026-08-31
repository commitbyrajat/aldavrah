package io.aldavrah.orchestrator.core;

import io.aldavrah.orchestrator.model.AgenticPattern;
import java.util.Optional;

public interface AgenticPatternCompilerRegistry {
    Optional<AgenticPatternCompiler<? extends AgenticPatternDefinition>> find(AgenticPattern pattern);
}
