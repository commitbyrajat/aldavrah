package io.aldavrah.orchestrator.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.aldavrah.orchestrator.model.AgentDefinition;
import io.aldavrah.orchestrator.model.AgenticPattern;
import io.aldavrah.orchestrator.model.AgentMessage;
import io.aldavrah.orchestrator.model.EdgeDefinition;
import io.aldavrah.orchestrator.model.Execution;
import io.aldavrah.orchestrator.model.ExecutionContext;
import io.aldavrah.orchestrator.model.ExecutionEvent;
import io.aldavrah.orchestrator.model.ExecutionNode;
import io.aldavrah.orchestrator.model.HumanTask;
import io.aldavrah.orchestrator.model.NodeDefinition;
import io.aldavrah.orchestrator.model.NodeType;
import io.aldavrah.orchestrator.model.RagDefinition;
import io.aldavrah.orchestrator.model.ToolDefinition;
import io.aldavrah.orchestrator.model.WorkflowDefinition;
import io.aldavrah.orchestrator.model.WorkflowVersion;
import java.lang.reflect.Executable;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArchitectureBoundaryTest {
    @Test
    void modelDoesNotExposeFrameworkTypes() {
        assertNoForbiddenApiTypes(
                List.of(
                        AgentDefinition.class,
                        AgenticPattern.class,
                        AgentMessage.class,
                        EdgeDefinition.class,
                        Execution.class,
                        ExecutionContext.class,
                        ExecutionEvent.class,
                        ExecutionNode.class,
                        HumanTask.class,
                        NodeDefinition.class,
                        NodeType.class,
                        RagDefinition.class,
                        ToolDefinition.class,
                        WorkflowDefinition.class,
                        WorkflowVersion.class),
                List.of("org.springframework", "org.jobrunr", "graphql", "dev.langchain4j", "io.opentelemetry"));
    }

    @Test
    void coreDoesNotExposeTransportOrDurableExecutorAdapterTypes() {
        assertNoForbiddenApiTypes(
                List.of(
                        AgenticPatternCompiler.class,
                        AgenticPatternCompilerRegistry.class,
                        AgenticPatternDefinition.class,
                        ExecutionRepository.class,
                        InvocationService.class,
                        NodeExecutor.class,
                        NodeExecutorRegistry.class,
                        OrchestrationEngine.class,
                        WorkflowCompiler.class,
                        WorkflowRepository.class,
                        WorkflowValidator.class),
                List.of("org.jobrunr", "graphql", "io.aldavrah.orchestrator.graphql", "io.aldavrah.orchestrator.a2a"));
    }

    private static void assertNoForbiddenApiTypes(List<Class<?>> sourceTypes, List<String> forbiddenPackages) {
        List<String> violations = new ArrayList<>();
        for (Class<?> sourceType : sourceTypes) {
            inspectType(sourceType.getSuperclass(), sourceType, forbiddenPackages, violations);
            for (Class<?> interfaceType : sourceType.getInterfaces()) {
                inspectType(interfaceType, sourceType, forbiddenPackages, violations);
            }
            for (var field : sourceType.getDeclaredFields()) {
                inspectType(field.getType(), sourceType, forbiddenPackages, violations);
            }
            for (RecordComponent component : sourceType.getRecordComponents() == null
                    ? new RecordComponent[0]
                    : sourceType.getRecordComponents()) {
                inspectType(component.getType(), sourceType, forbiddenPackages, violations);
            }
            for (var method : sourceType.getDeclaredMethods()) {
                inspectExecutable(method, sourceType, forbiddenPackages, violations);
                inspectType(method.getReturnType(), sourceType, forbiddenPackages, violations);
            }
            for (var constructor : sourceType.getDeclaredConstructors()) {
                inspectExecutable(constructor, sourceType, forbiddenPackages, violations);
            }
        }

        assertTrue(violations.isEmpty(), String.join(System.lineSeparator(), violations));
    }

    private static void inspectExecutable(
            Executable executable,
            Class<?> sourceType,
            List<String> forbiddenPackages,
            List<String> violations) {
        for (Class<?> parameterType : executable.getParameterTypes()) {
            inspectType(parameterType, sourceType, forbiddenPackages, violations);
        }
        for (Class<?> exceptionType : executable.getExceptionTypes()) {
            inspectType(exceptionType, sourceType, forbiddenPackages, violations);
        }
    }

    private static void inspectType(
            Class<?> referencedType,
            Class<?> sourceType,
            List<String> forbiddenPackages,
            List<String> violations) {
        if (referencedType == null) {
            return;
        }
        String packageName = referencedType.isArray()
                ? referencedType.getComponentType().getPackageName()
                : referencedType.getPackageName();
        if (forbiddenPackages.stream().anyMatch(packageName::startsWith)) {
            violations.add(sourceType.getName() + " exposes " + referencedType.getName());
        }
    }
}
