# Aldavrah AI Orchestrator

This repository is a Java 25+ Maven multi-module foundation for a durable AI agent and RAG orchestration platform.

## Generated Modules

The modules were created with `mvn archetype:generate` and then normalized into the architecture described in `SKILLS.md`.

Core Phase 1 modules:

- `orchestrator-model`: framework-independent domain records and enums.
- `orchestrator-core`: orchestration, invocation, event, repository, validation, and pattern compiler SPIs.
- `orchestrator-persistence`: application-state schema catalog.
- `orchestrator-runtime`: concrete registries and runtime composition primitives.

Adapter and later-phase modules are present as empty buildable modules until their integrations are implemented.

## Selected Versions

- Java: 25
- Spring Boot: 4.1.0
- JobRunr Community: 8.8.1
- LangChain4j: 1.19.0
- OpenTelemetry BOM: 1.65.0
- A2A Java SDK: 1.1.0.Final
- agentgateway: v1.4.1

## Build

```bash
./mvnw clean verify
```

If the wrapper is unavailable, use:

```bash
mvn clean verify
```

## Local Infrastructure

```bash
docker compose up -d
```

## Flow

```text
YAML
 -> JSON Schema validation
 -> semantic validation
 -> AgenticPatternCompiler
 -> WorkflowDefinition
 -> OrchestrationEngine
 -> JobRunr
 -> Agent / RAG / Tool / MCP / A2A
 -> Result
```

GraphQL and A2A adapters must call the shared `InvocationService`; they must not implement orchestration logic directly.
