package io.aldavrah.orchestrator.runtime;

import io.aldavrah.orchestrator.core.AgenticPatternCompiler;
import io.aldavrah.orchestrator.core.AgenticPatternCompilerRegistry;
import io.aldavrah.orchestrator.core.AgenticPatternDefinition;
import io.aldavrah.orchestrator.model.AgenticPattern;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class DefaultAgenticPatternCompilerRegistry implements AgenticPatternCompilerRegistry {
    private final Map<AgenticPattern, AgenticPatternCompiler<? extends AgenticPatternDefinition>> compilers;

    public DefaultAgenticPatternCompilerRegistry(
            Collection<AgenticPatternCompiler<? extends AgenticPatternDefinition>> compilers) {
        Objects.requireNonNull(compilers, "compilers");
        EnumMap<AgenticPattern, AgenticPatternCompiler<? extends AgenticPatternDefinition>> indexed =
                new EnumMap<>(AgenticPattern.class);
        for (AgenticPatternCompiler<? extends AgenticPatternDefinition> compiler : compilers) {
            AgenticPatternCompiler<? extends AgenticPatternDefinition> previous =
                    indexed.putIfAbsent(compiler.pattern(), compiler);
            if (previous != null) {
                throw new IllegalArgumentException("duplicate compiler for " + compiler.pattern());
            }
        }
        this.compilers = Map.copyOf(indexed);
    }

    @Override
    public Optional<AgenticPatternCompiler<? extends AgenticPatternDefinition>> find(AgenticPattern pattern) {
        return Optional.ofNullable(compilers.get(pattern));
    }
}
