# SKILLS.md

## 1. Mission

Build a production-grade, Java-native AI Agent and RAG Orchestration Platform.

The platform must combine:

* Java 25+
* Spring Boot
* Maven multi-module architecture
* JobRunr Community
* LangChain4j
* PostgreSQL
* Spring GraphQL
* OpenTelemetry
* agentgateway
* A2A
* MCP
* RAG
* Kubernetes
* Gateway API

The platform must support these agentic orchestration patterns as first-class YAML constructs:

* BDI — Belief, Desire, Intention
* Blackboard
* Debate
* GOAP — Goal Oriented Action Planning
* P2P — Peer-to-Peer
* Voting
* Generic DAG workflows

The platform must expose orchestration through:

1. GraphQL
2. A2A through agentgateway

The architecture must remain horizontally scalable.

Durable workflow state must never depend on local JVM memory.

---

# 2. Core Architecture

```text
                           CLIENTS
                              |
               +--------------+--------------+
               |                             |
               v                             v
        Applications                     AI Agents
               |                             |
            GraphQL                         A2A
               |                             |
               |                      +------v------+
               |                      | agentgateway|
               |                      +------+------+
               |                             |
               +--------------+--------------+
                              |
                              v
                     InvocationService
                              |
                              v
                    Agentic Workflow DSL
                              |
                              v
                  AgenticPatternCompiler
                              |
          +-------------------+-------------------+
          |         |         |        |          |
         BDI    Blackboard  Debate    GOAP       P2P
          |         |         |        |          |
          +-------------------+-------------------+
                              |
                           Voting
                              |
                              v
                    WorkflowDefinition
                              |
                              v
                    OrchestrationEngine
                              |
                              v
                           JobRunr
                              |
            +-----------------+-----------------+
            |                 |                 |
            v                 v                 v
          Agent              RAG              Tools
            |                 |                 |
            |                 |                MCP
            |                 |                 |
            +-----------------+-----------------+
                              |
                              v
                         LangChain4j
                              |
                 +------------+------------+
                 |            |            |
                LLM       Embeddings    Memory


Agent-to-Agent:

Agent
  |
  v
A2aRemoteAgentExecutor
  |
  v
agentgateway
  |
  v
Remote A2A Agent


Observability:

Client
  |
agentgateway
  |
GraphQL/A2A
  |
Orchestration
  |
JobRunr
  |
Agent/RAG/MCP/A2A
  |
OpenTelemetry
  |
OTel Collector
```

---

# 3. Responsibility Boundaries

## JobRunr

JobRunr is the durable execution plane.

Responsible for:

* persistent jobs
* scheduling
* distributed workers
* retries
* failure recovery
* background processing
* recurring jobs
* worker coordination

JobRunr must NOT understand:

* BDI
* Blackboard
* Debate
* GOAP
* P2P
* Voting
* RAG semantics
* A2A semantics

Do NOT fork JobRunr.

Do NOT modify JobRunr internals.

Do NOT depend on JobRunr Pro.

Use public Community APIs and Spring extension points.

---

## LangChain4j

LangChain4j is the AI abstraction/runtime layer.

Use it for functionality it already provides, including where applicable:

* ChatModel
* AI Services
* agents
* agentic capabilities
* tool calling
* MCP
* A2A
* RAG
* embedding models
* embedding stores
* memory
* guardrails
* structured output
* observability integrations

Before implementing agentic functionality manually, inspect current LangChain4j modules.

In particular evaluate current:

```text
langchain4j-agentic

langchain4j-agentic-patterns

langchain4j-agentic-a2a

langchain4j-agentic-mcp

langchain4j-observation

langchain4j-micrometer-metrics
```

Prefer composition/adaptation over duplicating LangChain4j functionality.

---

## Orchestration Engine

The custom orchestration layer owns:

* workflow definitions
* DAG execution
* state machines
* dependencies
* conditions
* parallel execution
* fan-out
* fan-in
* loops
* sub-workflows
* agentic patterns
* human-in-the-loop
* durable state
* execution lifecycle
* cancellation
* resume
* timeouts

---

## agentgateway

agentgateway is the AI connectivity and governance plane.

Responsible for:

* A2A ingress
* A2A egress
* MCP connectivity where configured
* routing
* authentication
* authorization/policies
* rate limiting
* traffic governance
* TLS
* agent connectivity
* gateway-level telemetry

agentgateway is NOT the orchestration engine.

---

## GraphQL

GraphQL is the application-facing API.

Responsible for:

* invoking agents
* invoking RAG
* starting workflows
* querying executions
* obtaining results
* subscriptions
* cancellation
* human-task interaction

---

## OpenTelemetry

OpenTelemetry provides:

* traces
* metrics
* log correlation
* context propagation

The complete execution must be traceable across asynchronous boundaries.

---

# 4. Maven Structure

Create:

```text
ai-orchestrator/
│
├── pom.xml
├── mvnw
├── mvnw.cmd
├── SKILLS.md
├── README.md
├── docker-compose.yml
│
├── docs/
│   ├── architecture.md
│   ├── workflow-dsl.md
│   ├── agentic-patterns.md
│   ├── graphql.md
│   ├── a2a.md
│   ├── observability.md
│   └── deployment.md
│
├── schemas/
│   ├── agentic-workflow.schema.json
│   └── patterns/
│       ├── bdi.schema.json
│       ├── blackboard.schema.json
│       ├── debate.schema.json
│       ├── goap.schema.json
│       ├── p2p.schema.json
│       └── voting.schema.json
│
├── orchestrator-model/
├── orchestrator-core/
├── orchestrator-persistence/
├── orchestrator-jobrunr/
├── orchestrator-langchain4j/
│
├── orchestrator-agent/
├── orchestrator-rag/
├── orchestrator-memory/
├── orchestrator-tool/
├── orchestrator-mcp/
│
├── orchestrator-patterns/
│   ├── orchestrator-pattern-bdi/
│   ├── orchestrator-pattern-blackboard/
│   ├── orchestrator-pattern-debate/
│   ├── orchestrator-pattern-goap/
│   ├── orchestrator-pattern-p2p/
│   └── orchestrator-pattern-voting/
│
├── orchestrator-observability/
│
├── orchestrator-graphql/
├── orchestrator-a2a/
├── orchestrator-rest/
│
├── orchestrator-runtime/
└── orchestrator-app/
```

Prevent cyclic dependencies.

---

# 5. Dependency Versions

At project generation time:

1. Determine latest stable JobRunr Community version.
2. Determine latest compatible stable LangChain4j release.
3. Determine compatible Spring Boot release.
4. Determine current OpenTelemetry BOM.
5. Determine current A2A Java SDK/library.
6. Determine current agentgateway release/API.
7. Record selected versions centrally.

Use Maven dependency management.

Do NOT silently use beta, milestone, RC or snapshot releases unless required by a feature and documented.

---

# 6. Domain Model

`orchestrator-model` must contain framework-independent models.

Create:

```text
WorkflowDefinition
WorkflowVersion

NodeDefinition
EdgeDefinition

Execution
ExecutionNode
ExecutionContext
ExecutionEvent

AgentDefinition
RagDefinition
ToolDefinition

HumanTask

AgentMessage
```

Enums:

```java
public enum NodeType {

    AGENT,

    A2A_AGENT,

    RAG,

    QUERY_REWRITE,
    EMBEDDING,
    VECTOR_SEARCH,
    KEYWORD_SEARCH,
    GRAPH_SEARCH,
    RERANK,
    CONTEXT_BUILDER,

    MCP_TOOL,
    JAVA_TOOL,

    CONDITION,
    PARALLEL,

    HUMAN,

    SUB_WORKFLOW
}
```

And:

```java
public enum AgenticPattern {

    WORKFLOW,

    BDI,

    BLACKBOARD,

    DEBATE,

    GOAP,

    P2P,

    VOTING
}
```

The model module must not depend on:

* Spring
* JobRunr
* GraphQL
* LangChain4j
* OpenTelemetry

---

# 7. Core SPI

Create:

```java
public interface NodeExecutor {

    NodeType type();

    NodeResult execute(
        ExecutionContext context,
        NodeDefinition node
    ) throws Exception;
}
```

Create:

```text
NodeExecutorRegistry

WorkflowCompiler
WorkflowValidator

ExecutionContextFactory

ExecutionRepository
WorkflowRepository

ExecutionEventPublisher
ExecutionEventSubscriber
```

Main orchestration interface:

```java
public interface OrchestrationEngine {

    UUID start(
        WorkflowDefinition workflow,
        Map<String, Object> input
    );

    void scheduleNext(
        UUID executionId,
        String completedNodeId,
        NodeResult result
    );

    void resume(UUID executionId);

    void cancel(UUID executionId);
}
```

---

# 8. Unified Invocation Service

GraphQL and A2A must share the same invocation layer.

Create:

```java
public interface InvocationService {

    InvocationResult invokeAgent(
        AgentInvocation invocation
    );

    InvocationResult invokeRag(
        RagInvocation invocation
    );

    InvocationResult invokeWorkflow(
        WorkflowInvocation invocation
    );
}
```

Architecture:

```text
 GraphQL             A2A
    |                 |
    v                 v
GraphQlAdapter    A2aAdapter
    |                 |
    +--------+--------+
             |
             v
      InvocationService
             |
             v
    OrchestrationEngine
```

Never implement orchestration logic inside protocol adapters.

---

# 9. JobRunr Integration

Use JobRunr Community as the durable executor.

Create:

```text
OrchestrationJob

OrchestrationJobHandler

JobRunrOrchestrationScheduler

JobRunrExecutionFilter

JobRunrTelemetryFilter
```

Example job:

```java
public record OrchestrationJob(

    UUID executionId,

    UUID workflowId,

    String nodeId,

    NodeType nodeType,

    String traceParent,

    String traceState

) implements JobRequest {
}
```

Keep JobRequest small.

Never serialize:

* Spring beans
* LangChain4j agents
* LLM clients
* vector stores
* entire documents
* huge prompts
* workflow state

Reference persisted data using identifiers.

---

# 10. Durable State

JobRunr tables are NOT the workflow database.

Use PostgreSQL for application state.

Create:

```text
workflow_definition
workflow_version

execution
execution_node
execution_variable
execution_event

agent_definition
agent_version

rag_definition
rag_version

tool_definition

human_task

agent_message

a2a_task
```

JobRunr and orchestration schemas must remain logically separated.

---

# 11. Execution Node

Persist:

```text
execution_id

node_id

jobrunr_job_id

status

input_json

output_json

attempt

trace_id

span_id

started_at

completed_at

error_type

error_message
```

Use JSONB where appropriate.

---

# 12. Generic Workflow DSL

Support:

```yaml
apiVersion: orchestrator.ai/v1

kind: AgenticWorkflow

metadata:
  name: wealth-analysis
  version: 1

spec:

  pattern: workflow

  nodes:

    - id: research
      type: RAG
      ref: wealth-research

    - id: risk
      type: AGENT
      ref: risk-agent

    - id: advisor
      type: AGENT
      ref: wealth-advisor

  edges:

    - from: research
      to: risk

    - from: risk
      to: advisor
```

---

# 13. Agentic Pattern Architecture

High-level patterns must compile into the common workflow model.

```text
BDI ----------+
Blackboard ---+
Debate -------+
GOAP ---------+----> WorkflowDefinition
P2P ----------+              |
Voting -------+              v
                       OrchestrationEngine
                              |
                              v
                           JobRunr
```

Do NOT build separate durable execution engines.

---

# 14. Pattern Compiler SPI

Create:

```java
public interface AgenticPatternDefinition {

    AgenticPattern pattern();
}
```

And:

```java
public interface AgenticPatternCompiler
        <T extends AgenticPatternDefinition> {

    AgenticPattern pattern();

    CompiledWorkflow compile(T definition);
}
```

Implement:

```text
BdiPatternCompiler

BlackboardPatternCompiler

DebatePatternCompiler

GoapPatternCompiler

P2pPatternCompiler

VotingPatternCompiler
```

Create:

```text
AgenticPatternCompilerRegistry
```

---

# 15. BDI

BDI represents:

```text
Beliefs
   |
   v
Desires
   |
   v
Intentions
   |
   v
Plan
   |
   v
Action
   |
   v
Observe
   |
   +----> update beliefs
```

Create:

```text
BdiState
Belief
Desire
Intention
BdiPlan
BdiAction
```

Persist BDI state.

Do not keep beliefs solely inside prompts.

---

# 16. BDI YAML

```yaml
apiVersion: orchestrator.ai/v1
kind: AgenticWorkflow

metadata:
  name: portfolio-bdi
  version: 1

spec:

  pattern: bdi

  agents:

    advisor:
      ref: wealth-advisor

  patternConfig:

    agent: advisor

    beliefs:

      sources:

        - type: input
          key: portfolio

        - type: rag
          ref: wealth-knowledge

        - type: mcp
          server: portfolio-mcp
          tool: getPortfolio

    desires:

      - id: reduce-risk
        description: Reduce portfolio concentration risk
        priority: 100

      - id: improve-return
        description: Improve risk-adjusted return
        priority: 80

    intentionSelection:
      strategy: priority

    planning:
      strategy: goap

    execution:
      maxIterations: 10

      stopWhen:
        type: goal-satisfied

    observation:
      updateBeliefs: true
```

BDI may use GOAP as its planner.

---

# 17. Blackboard

Architecture:

```text
                  Blackboard
              /       |       \
             /        |        \
            v         v         v
        Agent A    Agent B    Agent C
             \        |        /
              \       |       /
               +------+------+
                      |
                  Controller
```

Create:

```text
Blackboard
BlackboardEntry
BlackboardSection
BlackboardController
BlackboardContribution
```

Blackboard state must be durable.

---

# 18. Blackboard YAML

```yaml
apiVersion: orchestrator.ai/v1
kind: AgenticWorkflow

metadata:
  name: investment-blackboard
  version: 1

spec:

  pattern: blackboard

  agents:

    researcher:
      ref: research-agent

    fundamental:
      ref: fundamental-agent

    technical:
      ref: technical-agent

    risk:
      ref: risk-agent

  patternConfig:

    blackboard:

      sections:

        - research
        - fundamentals
        - technicals
        - risks
        - recommendations

    contributors:

      - agent: researcher
        writes:
          - research

      - agent: fundamental
        reads:
          - research
        writes:
          - fundamentals

      - agent: technical
        reads:
          - research
        writes:
          - technicals

      - agent: risk
        reads:
          - fundamentals
          - technicals
        writes:
          - risks

    controller:

      strategy: event-driven

      maxIterations: 10

      completion:

        type: sections-complete

        required:
          - fundamentals
          - technicals
          - risks
```

Persist:

```text
blackboard

blackboard_entry

blackboard_event
```

---

# 19. Debate

Architecture:

```text
                    Topic
                      |
           +----------+----------+
           |          |          |
           v          v          v
         Bull        Bear       Risk
           |          |          |
           +----------+----------+
                      |
                   Round 1
                      |
                Counterarguments
                      |
                   Round N
                      |
                    Judge
                      |
                    Result
```

Participant execution should occur in parallel.

---

# 20. Debate YAML

```yaml
apiVersion: orchestrator.ai/v1
kind: AgenticWorkflow

metadata:
  name: investment-debate
  version: 1

spec:

  pattern: debate

  agents:

    bull:
      ref: bullish-analyst

    bear:
      ref: bearish-analyst

    risk:
      ref: risk-analyst

    judge:
      ref: investment-judge

  patternConfig:

    participants:
      - bull
      - bear
      - risk

    topic:
      from: input.query

    rounds: 3

    roundConfig:
      exposeOtherResponses: true
      responseMode: critique

    judge:

      agent: judge

      criteria:
        - evidence
        - reasoning
        - risk-awareness
        - relevance

      output:
        includeScores: true
        includeReasoning: true
```

Do not block a worker waiting for parallel participants.

Use persisted fan-in state.

---

# 21. GOAP

GOAP represents:

```text
Current State
      |
      v
Goal
      |
      v
Actions
      |
      v
Planner
      |
      v
Plan
      |
      v
Execute
      |
      v
Observe
      |
 Goal reached?
   /     \
 no       yes
 |         |
Replan     END
```

Create:

```text
GoapState
GoapGoal
GoapAction
GoapPlan
```

Every action has:

```text
preconditions

effects

cost

executor
```

---

# 22. GOAP YAML

```yaml
apiVersion: orchestrator.ai/v1
kind: AgenticWorkflow

metadata:
  name: portfolio-goap
  version: 1

spec:

  pattern: goap

  patternConfig:

    initialState:

      portfolioLoaded: false
      researchAvailable: false
      riskCalculated: false
      recommendationGenerated: false

    goal:

      recommendationGenerated: true

    planner:

      strategy: lowest-cost

      allowReplanning: true

      maxDepth: 20

    actions:

      - id: load-portfolio

        cost: 1

        preconditions:
          portfolioLoaded: false

        effects:
          portfolioLoaded: true

        executor:
          type: mcp
          server: portfolio-mcp
          tool: getPortfolio

      - id: research

        cost: 2

        preconditions:
          portfolioLoaded: true

        effects:
          researchAvailable: true

        executor:
          type: rag
          ref: wealth-research

      - id: calculate-risk

        cost: 2

        preconditions:
          portfolioLoaded: true

        effects:
          riskCalculated: true

        executor:
          type: agent
          ref: risk-agent

      - id: recommendation

        cost: 3

        preconditions:
          researchAvailable: true
          riskCalculated: true

        effects:
          recommendationGenerated: true

        executor:
          type: agent
          ref: wealth-advisor
```

---

# 23. GOAP Planner SPI

Create:

```java
public interface GoapPlanner {

    GoapPlan plan(
        GoapState currentState,
        GoapGoal goal,
        List<GoapAction> actions
    );
}
```

Initial implementations:

```text
LowestCostGoapPlanner

AStarGoapPlanner

LlmGoapPlanner
```

Prefer deterministic planning where possible.

Do not use an LLM when normal graph search solves the problem.

---

# 24. P2P

P2P represents agent collaboration topology.

P2P is NOT synonymous with A2A.

P2P = collaboration topology.

A2A = communication protocol.

Architecture:

```text
A <------> B
^          ^
|          |
v          v
C <------> D
```

---

# 25. P2P YAML

```yaml
apiVersion: orchestrator.ai/v1
kind: AgenticWorkflow

metadata:
  name: research-p2p
  version: 1

spec:

  pattern: p2p

  agents:

    macro:
      ref: macro-agent

    equity:
      ref: equity-agent

    risk:
      ref: risk-agent

    portfolio:
      ref: portfolio-agent

  patternConfig:

    peers:
      - macro
      - equity
      - risk
      - portfolio

    topology:
      type: mesh

    communication:
      protocol: a2a
      gateway: agentgateway

    routing:
      strategy: capability

    limits:

      maxMessages: 50

      maxHops: 10

      maxTokens: 100000

      timeout: 5m

    completion:
      strategy: consensus
```

---

# 26. P2P Topologies

Support:

```text
mesh
ring
explicit
```

Example explicit topology:

```yaml
topology:

  type: explicit

  connections:

    - from: macro
      to: equity

    - from: equity
      to: risk

    - from: risk
      to: portfolio
```

P2P workflows require termination limits.

Prevent uncontrolled agent loops.

---

# 27. P2P Messages

Persist:

```text
message_id

execution_id

conversation_id

from_agent

to_agent

parent_message_id

hop

content_json

created_at
```

Do not use agentgateway logs as workflow state.

---

# 28. Voting

Voting must be deterministic after agents produce their votes.

Architecture:

```text
                  Question
                     |
        +------------+------------+
        |            |            |
        v            v            v
      Agent A      Agent B      Agent C
        |            |            |
       Vote         Vote         Vote
        |            |            |
        +------------+------------+
                     |
                  Aggregator
                     |
                   Result
```

---

# 29. Voting YAML

```yaml
apiVersion: orchestrator.ai/v1
kind: AgenticWorkflow

metadata:
  name: investment-vote
  version: 1

spec:

  pattern: voting

  agents:

    fundamental:
      ref: fundamental-agent

    technical:
      ref: technical-agent

    risk:
      ref: risk-agent

    macro:
      ref: macro-agent

  patternConfig:

    voters:

      - agent: fundamental
        weight: 0.30

      - agent: technical
        weight: 0.20

      - agent: risk
        weight: 0.30

      - agent: macro
        weight: 0.20

    choices:
      - BUY
      - HOLD
      - SELL

    voting:

      strategy: weighted-majority

      quorum: 0.75

      tieBreaker:
        agent: risk

    output:

      includeVotes: true
      includeConfidence: true
      includeReasoning: true
```

---

# 30. Voting SPI

Create:

```java
public interface VotingStrategy {

    VotingResult calculate(
        VotingDefinition definition,
        List<AgentVote> votes
    );
}
```

Implement:

```text
MajorityVotingStrategy

WeightedMajorityVotingStrategy

UnanimousVotingStrategy

RankedChoiceVotingStrategy

ConsensusThresholdVotingStrategy
```

Do NOT use an LLM to count votes.

---

# 31. Agent Definition

Agents must be configuration driven.

Example:

```yaml
agents:

  wealth-advisor:

    model:

      provider: openai

      model: configurable

    systemPrompt: |
      Act as a wealth advisory agent.

    memory:

      type: postgres

    tools:

      - portfolio-mcp

    rag:

      knowledgeBase: wealth

    maxIterations: 10

    a2a:

      enabled: true

      route: /agents/wealth-advisor
```

Do not hard-code model providers.

---

# 32. Agent Registry

Create:

```text
AgentFactory

AgentRegistry

ChatModelRegistry

AgentDefinitionRepository

AgentNodeExecutor
```

The runtime must dynamically construct agents from definitions.

---

# 33. Local and Remote Agents

Patterns must support:

```yaml
agents:

  research:

    ref: research-agent

    transport: local


  risk:

    ref: risk-agent

    transport: a2a
```

Mapping:

```text
LOCAL

AgentNodeExecutor
       |
       v
LangChain4j


A2A

A2aRemoteAgentExecutor
       |
       v
agentgateway
       |
       v
Remote Agent
```

---

# 34. RAG Architecture

RAG must itself be orchestratable.

Do NOT make RAG one opaque call.

Support:

```text
Query
 |
 v
Rewrite
 |
 +--------------+--------------+
 |              |              |
 v              v              v
Vector       Keyword         Graph
Search       Search          Search
 |              |              |
 +--------------+--------------+
                |
                v
              Fusion
                |
                v
             Rerank
                |
                v
          Context Builder
                |
                v
               LLM
                |
                v
          Grounding Check
```

---

# 35. RAG Executors

Create:

```text
QueryRewriteNodeExecutor

EmbeddingNodeExecutor

VectorSearchNodeExecutor

KeywordSearchNodeExecutor

GraphSearchNodeExecutor

RerankNodeExecutor

ContextBuilderNodeExecutor

RagNodeExecutor
```

Use LangChain4j abstractions wherever appropriate.

---

# 36. RAG YAML

Example:

```yaml
rag:

  wealth-research:

    queryTransformer:
      type: llm

    retrievers:

      - type: qdrant
        collection: wealth
        topK: 20

      - type: elasticsearch
        index: research
        topK: 20

      - type: graph
        graph: wealth-ontology
        topK: 10

    fusion:
      strategy: reciprocal-rank-fusion

    reranker:
      model: configurable

    finalTopK: 10
```

Retriever providers must be pluggable.

---

# 37. MCP

MCP is primarily:

```text
Agent -> Tool

Agent -> API

Agent -> Data
```

Create:

```text
McpServerRegistry

McpToolExecutor

ToolRegistry

ToolExecutor
```

An agent may dynamically receive MCP tools.

---

# 38. A2A

A2A is primarily:

```text
Agent -> Agent

Agent discovery

Agent skills

Long-running agent tasks

Agent collaboration
```

Create module:

```text
orchestrator-a2a
```

Create:

```text
A2aAgentController

A2aAgentCardService

A2aSkillRegistry

A2aSkillInvocationResolver

A2aRequestMapper

A2aResponseMapper

A2aExecutionService

A2aTaskService

A2aClient

A2aAgentRegistry

A2aRemoteAgentExecutor
```

Do NOT call LangChain4j directly from A2A controllers.

---

# 39. Agent Cards

Externally exposed agents must provide A2A Agent Cards.

Generate cards from `AgentDefinition`.

Example:

```yaml
a2a:

  enabled: true

  version: 1.0.0

  streaming: true

  inputModes:
    - text

  outputModes:
    - text

  skills:

    - id: portfolio-analysis

      name: Portfolio Analysis

      description: >
        Analyse investment portfolios.

      tags:
        - portfolio
        - wealth

    - id: investment-research

      name: Investment Research

      description: >
        Perform RAG-backed investment research.

      tags:
        - research
        - rag
```

Never maintain duplicate manually coded Agent Cards.

---

# 40. A2A Skill Mapping

A skill may map to:

```text
Agent

RAG

Workflow

Agentic Pattern Workflow
```

Example:

```text
portfolio-analysis
       |
       v
   BDI Workflow


investment-research
       |
       v
  RAG Workflow


collaborative-analysis
       |
       v
 Debate Workflow
       |
       v
 Voting Workflow
```

Create:

```text
A2aSkillInvocationResolver
```

---

# 41. agentgateway

All governed external A2A communication must go through agentgateway.

Architecture:

```text
A2A Client
    |
    v
agentgateway
    |
    v
orchestrator-a2a
    |
    v
InvocationService
    |
    v
OrchestrationEngine
```

Outbound:

```text
Agent A
    |
    v
A2aRemoteAgentExecutor
    |
    v
agentgateway
    |
    v
Agent B
```

---

# 42. Kubernetes agentgateway Integration

Before generating Kubernetes resources:

1. Inspect selected agentgateway version.
2. Inspect its A2A documentation.
3. Inspect current CRDs.
4. Inspect `AgentgatewayBackend`.
5. Inspect Gateway API requirements.
6. Inspect supported A2A version.

Prefer the current `AgentgatewayBackend` A2A integration when supported.

Conceptual topology:

```text
Gateway
   |
HTTPRoute
   |
AgentgatewayBackend
   |
ClusterIP Service
   |
orchestrator-a2a
```

Do not guess CRD fields.

---

# 43. Per-Agent Routes

Support:

```text
/agents/wealth-advisor

/agents/research-agent

/agents/risk-agent
```

Conceptually:

```text
/agents/wealth-advisor
          |
          v
     agentgateway
          |
          v
  orchestrator-a2a
          |
          v
    wealth-advisor
```

Use gateway-facing URLs in externally advertised Agent Cards.

Never expose Kubernetes internal DNS names to external clients.

---

# 44. A2A Tasks

Persist mapping:

```text
a2a_task_id

execution_id

agent_id

skill_id

context_id

status

created_at

updated_at

completed_at
```

Relationship:

```text
A2A Task
    |
    | 1:1
    v
Execution
    |
    | 1:N
    v
ExecutionNode
```

Execution remains the source of truth.

---

# 45. GraphQL

Use Spring for GraphQL.

Queries:

```graphql
type Query {

    execution(id: ID!): Execution

    executions(
        status: ExecutionStatus
        limit: Int
    ): [Execution!]!

    agent(id: ID!): Agent

    rag(id: ID!): RagPipeline

    agenticWorkflow(
        name: String!
        version: Int
    ): AgenticWorkflow

    agenticState(
        executionId: ID!
    ): AgenticState
}
```

---

# 46. GraphQL Mutations

```graphql
type Mutation {

    invokeAgent(
        input: AgentInvocationInput!
    ): AgentInvocationResult!

    invokeRag(
        input: RagInvocationInput!
    ): RagInvocationResult!

    startWorkflow(
        input: WorkflowInvocationInput!
    ): WorkflowInvocationResult!

    cancelExecution(
        executionId: ID!
    ): Execution!

    approveHumanTask(
        taskId: ID!
        input: JSON
    ): HumanTask!

    rejectHumanTask(
        taskId: ID!
        reason: String
    ): HumanTask!
}
```

Do NOT create separate mutations for:

```text
startBdi
startDebate
startGoap
...
```

All patterns are workflows.

---

# 47. Invocation Modes

Support:

```text
ASYNC

WAIT_FOR_RESULT
```

ASYNC:

```text
GraphQL
   |
   v
Create Execution
   |
   v
JobRunr
   |
return executionId
```

WAIT_FOR_RESULT:

```text
GraphQL
   |
   v
Create Execution
   |
   v
JobRunr
   |
wait for completion event
   |
result OR timeout
```

GraphQL must never execute the AI workflow itself.

A GraphQL timeout must not cancel the underlying job.

---

# 48. GraphQL Subscriptions

Provide:

```graphql
type Subscription {

    executionUpdated(
        executionId: ID!
    ): ExecutionEvent!

    agentOutput(
        executionId: ID!
    ): AgentOutputEvent!

    workflowEvents(
        executionId: ID!
    ): ExecutionEvent!
}
```

Use the common `ExecutionEventPublisher`.

---

# 49. Event Architecture

```text
                     ExecutionEventPublisher
                              |
            +-----------------+----------------+
            |                 |                |
            v                 v                v
         GraphQL             A2A        Observability
      Subscription        Streaming
```

Design the event SPI so transport can later use:

* NATS
* Kafka
* Redis Streams
* another event bus

without changing the orchestration engine.

---

# 50. Human-in-the-Loop

Support:

```text
Agent
  |
  v
Human Approval
  |
  +---- reject ---> Agent
  |
  +---- approve --> Tool
```

HUMAN nodes must NOT block JobRunr workers.

Persist:

```text
WAITING_FOR_HUMAN
```

Create:

```text
HumanTaskService

approve()

reject()

provideInput()
```

Human interaction schedules subsequent work.

---

# 51. Pattern Composition

Patterns must be composable.

Example:

```text
                        BDI
                         |
                  Select Intention
                         |
                         v
                       GOAP
                         |
                     Plan Work
                         |
            +------------+------------+
            |                         |
            v                         v
       Blackboard                  Debate
            |                         |
       Specialists                Critics
            |                         |
            +------------+------------+
                         |
                         v
                       Voting
                         |
                         v
                       Action
                         |
                         v
                    Observation
                         |
                         +----> Beliefs
```

Support named sub-workflows:

```yaml
executor:

  type: workflow

  ref: investment-debate
```

Prefer references over deeply nested YAML.

---

# 52. Workflow Versioning

Every workflow is versioned.

```yaml
metadata:

  name: investment-analysis

  version: 3
```

Execution must store the exact version.

Running executions must never silently switch definitions.

---

# 53. OpenTelemetry

Create:

```text
orchestrator-observability
```

Use OTLP.

Architecture:

```text
Application
     |
    OTLP
     |
     v
OpenTelemetry Collector
     |
     +----> Tempo / Jaeger
     |
     +----> Prometheus
     |
     +----> Logging backend
```

Do not couple business code directly to Tempo, Grafana, Jaeger or Prometheus.

---

# 54. Trace Propagation

Required trace:

```text
A2A / GraphQL
      |
      v
agentgateway
      |
      v
InvocationService
      |
      v
OrchestrationEngine
      |
      v
JobRunr enqueue
      |
      v
JobRunr worker
      |
      v
Pattern
      |
      +---- Agent
      |
      +---- RAG
      |
      +---- MCP
      |
      +---- A2A
```

The same distributed trace must survive asynchronous JobRunr boundaries.

---

# 55. JobRunr Trace Context

Capture:

```text
traceparent
tracestate
```

when scheduling.

Restore context inside the JobRunr worker.

Never assume ThreadLocal context survives queue boundaries.

---

# 56. Core Spans

Create semantic/domain spans such as:

```text
orchestrator.workflow

orchestrator.node

agent.execute

rag.retrieve

rag.vector_search

rag.keyword_search

rag.graph_search

rag.rerank

llm.chat

llm.embedding

tool.execute

mcp.call

a2a.request

a2a.remote_agent
```

Prefer official OpenTelemetry semantic conventions where available.

---

# 57. Pattern Spans

### BDI

```text
bdi.belief.evaluate
bdi.desire.evaluate
bdi.intention.select
bdi.plan
bdi.action
bdi.observe
```

### Blackboard

```text
blackboard.read
blackboard.write
blackboard.controller
blackboard.contributor
```

### Debate

```text
debate.round
debate.argument
debate.critique
debate.judge
```

### GOAP

```text
goap.plan
goap.action
goap.replan
```

### P2P

```text
p2p.message
p2p.route
p2p.agent
```

### Voting

```text
voting.request
voting.vote
voting.aggregate
```

---

# 58. Metrics

Expose:

```text
orchestrator.execution.count

orchestrator.execution.duration

orchestrator.execution.failure.count


orchestrator.node.count

orchestrator.node.duration

orchestrator.node.failure.count


agent.execution.count

agent.execution.duration


rag.retrieval.duration

rag.documents.retrieved


llm.request.count

llm.request.duration

llm.token.input

llm.token.output

llm.error.count


tool.execution.count

tool.execution.duration


mcp.request.count

mcp.request.duration


a2a.request.count

a2a.request.duration

a2a.task.count

a2a.task.duration


human.wait.duration
```

Never use high-cardinality IDs as metric labels.

---

# 59. Telemetry Privacy

Default:

```yaml
orchestrator:

  observability:

    capture-prompts: false

    capture-responses: false
```

Never automatically export:

* API keys
* credentials
* authorization headers
* complete documents
* sensitive customer information

---

# 60. Structured Logging

Correlate logs with:

```text
trace_id

span_id

execution_id

workflow_id

node_id

agent_id
```

Use structured JSON logging where appropriate.

---

# 61. Agentic Events

Support events including:

```text
EXECUTION_STARTED
EXECUTION_COMPLETED
EXECUTION_FAILED

NODE_STARTED
NODE_COMPLETED
NODE_FAILED

BDI_BELIEF_UPDATED
BDI_DESIRE_SELECTED
BDI_INTENTION_CREATED

GOAP_PLAN_CREATED
GOAP_REPLANNED

BLACKBOARD_UPDATED
BLACKBOARD_AGENT_TRIGGERED

DEBATE_ROUND_STARTED
DEBATE_ARGUMENT_RECEIVED
DEBATE_COMPLETED

P2P_MESSAGE_SENT
P2P_MESSAGE_RECEIVED

VOTE_REQUESTED
VOTE_RECEIVED
VOTING_COMPLETED

HUMAN_INPUT_REQUIRED
HUMAN_INPUT_RECEIVED
```

---

# 62. YAML Validation

Create JSON Schema for the DSL.

Validate before compilation.

Then perform semantic validation using:

```text
AgenticWorkflowValidator
```

Examples:

* Debate judge must exist.
* Voting weights must be valid.
* GOAP executors must exist.
* Blackboard sections must exist.
* P2P connections must reference peers.
* BDI desires must have unique IDs.
* referenced agents must exist.
* referenced workflows must exist.
* referenced MCP servers/tools must exist.

Return multiple validation errors when practical.

---

# 63. Idempotency

Every node should be idempotent where possible.

Execution identity:

```text
executionId + nodeId + attempt
```

Never repeat successfully completed side-effecting operations unless explicitly configured.

Pass idempotency keys to MCP/REST services where supported.

---

# 64. Retries

Differentiate:

```text
retryable
```

and:

```text
non-retryable
```

failures.

Every failure must:

1. update node state
2. update execution state if necessary
3. create event
4. record telemetry
5. allow JobRunr retry when appropriate

---

# 65. Concurrency

Assume:

```text
                  PostgreSQL
                      |
        +-------------+-------------+
        |             |             |
        v             v             v
      Pod 1         Pod 2         Pod 3
        |             |             |
        +-------------+-------------+
                      |
                   JobRunr
```

Never rely on local JVM state for correctness.

Use optimistic/pessimistic concurrency appropriately.

---

# 66. Security

Provide:

```text
ExecutionAuthorizationService

AgentAuthorizationService

ToolAuthorizationService

WorkflowAuthorizationService
```

External A2A traffic must normally pass through agentgateway.

The internal A2A service should be:

```text
ClusterIP
```

unless explicitly configured otherwise.

Use agentgateway for gateway-level:

```text
Authentication
Authorization
Policy
Rate limits
TLS
Traffic governance
```

Keep application authorization hooks for defense in depth.

---

# 67. Testing

Use:

* JUnit
* Spring Boot Test
* Testcontainers
* ArchUnit

Tests must cover:

```text
GraphQL -> Agent

GraphQL -> RAG

GraphQL -> Workflow

A2A -> Agent

A2A -> Workflow

Agent -> A2A Agent

Agent -> MCP

BDI

Blackboard

Debate

GOAP

P2P

Voting

nested patterns

parallel fan-out/fan-in

human wait/resume

JobRunr retry

JobRunr restart recovery

multi-worker execution

OpenTelemetry propagation

GraphQL WAIT_FOR_RESULT timeout

GraphQL subscriptions
```

---

# 68. ArchUnit

Enforce:

```text
model
  must not depend on Spring

core
  must not depend on JobRunr

core
  must not depend on GraphQL

core
  must not depend on A2A

patterns
  must not depend on GraphQL

patterns
  must not depend on agentgateway

graphql
  may depend on core

a2a
  may depend on core

jobrunr
  may depend on core

runtime
  composes implementations

app
  composes everything
```

---

# 69. Docker Compose

Provide local infrastructure for:

```text
PostgreSQL

OpenTelemetry Collector

Prometheus

Grafana

Tempo

Qdrant
```

Where practical also provide a local agentgateway profile.

Application telemetry goes to:

```text
Application
    |
   OTLP
    |
OTel Collector
```

---

# 70. Kubernetes

Provide production-ready resources/Helm support for:

```text
ai-orchestrator

PostgreSQL connectivity

agentgateway connectivity

Gateway API

A2A routes

ConfigMaps

Secrets references

ServiceAccounts

NetworkPolicies

PodDisruptionBudget

HorizontalPodAutoscaler

readiness probes

liveness probes
```

Do not bundle production PostgreSQL unless explicitly requested.

---

# 71. Configuration

Example:

```yaml
orchestrator:

  jobrunr:

    workers: 8

  graphql:

    wait-timeout: 30s

  observability:

    enabled: true

    capture-prompts: false

    capture-responses: false

    service-name: ai-orchestrator

  agents:

    location: classpath:/agents/

  rag:

    location: classpath:/rag/

  workflows:

    location: classpath:/workflows/

  a2a:

    enabled: true

    gateway:
      enabled: true
```

Secrets must come from environment variables or secret providers.

Never commit API keys.

---

# 72. Implementation Strategy

Implement incrementally.

## Phase 1 — Foundation

Create:

```text
parent Maven project

model

core

persistence

runtime
```

Build must pass.

---

## Phase 2 — JobRunr

Implement:

```text
JobRequest

JobRequestHandler

scheduler

execution state

retry integration

restart recovery
```

---

## Phase 3 — LangChain4j

Implement:

```text
ChatModelRegistry

AgentFactory

AgentRegistry

AgentNodeExecutor
```

First create one working local agent.

---

## Phase 4 — RAG

Implement:

```text
query transformation

vector retrieval

keyword retrieval

graph retrieval

fusion

reranking

context construction
```

---

## Phase 5 — GraphQL

Implement:

```text
invokeAgent

invokeRag

startWorkflow

execution query

WAIT_FOR_RESULT

subscriptions
```

---

## Phase 6 — OpenTelemetry

Implement:

```text
GraphQL
   |
Orchestrator
   |
JobRunr
   |
Agent/RAG
   |
LLM/MCP
```

as one trace.

---

## Phase 7 — Agentic Patterns

Implement in this order:

```text
Voting

Debate

Blackboard

GOAP

BDI

P2P
```

Each pattern must compile to the common execution representation.

---

## Phase 8 — A2A

Implement:

```text
Agent Card

skills

A2A task mapping

A2A invocation

streaming

A2A remote agents
```

---

## Phase 9 — agentgateway

Deploy:

```text
A2A Server
     |
ClusterIP
     |
AgentgatewayBackend
     |
HTTPRoute
     |
agentgateway
```

Test inbound and outbound A2A.

---

## Phase 10 — Production Hardening

Implement:

```text
idempotency

authorization

timeouts

cancellation

rate-control hooks

resource limits

NetworkPolicies

integration tests

ArchUnit

failure recovery
```

---

# 73. Coding Rules

Use:

* Java records for immutable DTOs
* sealed interfaces where useful
* constructor injection
* Jakarta APIs
* Spring configuration properties
* SLF4J
* immutable definitions
* explicit interfaces
* composition

Avoid:

* field injection
* static registries
* ThreadLocal workflow state
* giant God services
* GraphQL business logic
* A2A business logic
* direct DB access from controllers
* blocking JobRunr workers
* large JobRunr payloads
* framework classes in domain models

---

# 74. Do Not Reinvent Existing Functionality

Before writing functionality manually, inspect:

1. JDK
2. Spring
3. JobRunr Community
4. LangChain4j
5. OpenTelemetry
6. A2A Java ecosystem
7. agentgateway

In particular, current LangChain4j agentic modules must be evaluated before implementing equivalent agentic runtime primitives.

Our platform should primarily provide:

```text
Durability
+
Composition
+
Agentic DSL
+
Protocol integration
+
Governance
+
Observability
```

rather than rewriting existing AI framework functionality.

---

# 75. Example Complete Workflow

The final platform must demonstrate a workflow resembling:

```text
                        A2A Client
                            |
                            v
                       agentgateway
                            |
                            v
                       BDI Agent
                            |
                    Select Intention
                            |
                            v
                          GOAP
                            |
                         Plan
                            |
              +-------------+-------------+
              |                           |
              v                           v
         Blackboard                   Debate
              |                           |
      +-------+-------+            +------+------+
      |       |       |            |      |      |
      v       v       v            v      v      v
 Fundamental Tech    Risk         Bull   Bear   Risk
      |       |       |            |      |      |
      +-------+-------+            +------+------+
              |                           |
              +-------------+-------------+
                            |
                            v
                          Voting
                            |
                            v
                       BDI Action
                            |
                  +---------+---------+
                  |                   |
                  v                   v
                 MCP               A2A Agent
                  |                   |
                  v                   v
                Tool             agentgateway
                                      |
                                      v
                                 Remote Agent
```

Every significant step must be durable and observable.

---

# 76. Definition of Done

The platform is complete when this works:

```text
GraphQL Client                      A2A Client
      |                                  |
      |                            agentgateway
      |                                  |
      +----------------+-----------------+
                       |
                       v
                InvocationService
                       |
                       v
                Agentic Workflow
                       |
        +--------------+--------------+
        |       |      |      |       |
       BDI     BB   Debate   GOAP    P2P
        |       |      |      |       |
        +--------------+--------------+
                       |
                     Voting
                       |
                       v
              WorkflowDefinition
                       |
                       v
              OrchestrationEngine
                       |
                       v
                    JobRunr
                       |
          +------------+-------------+
          |            |             |
          v            v             v
        Agent          RAG           Tool
          |            |             |
          |            |            MCP
          |
          +---------- A2A
                       |
                  agentgateway
```

The same execution must be:

* durable
* resumable
* horizontally scalable
* observable
* protocol-independent
* versioned
* idempotent where possible

and traceable through OpenTelemetry.

---

# 77. Final Architectural Rules

These rules are non-negotiable:

```text
GraphQL
    =
Application API


A2A
    =
Agent interoperability protocol


MCP
    =
Agent-to-tool/data protocol


agentgateway
    =
AI connectivity + security + governance plane


Agentic YAML
    =
Declarative orchestration definition


Pattern Compiler
    =
Agentic semantics -> execution graph


OrchestrationEngine
    =
Workflow control plane


JobRunr
    =
Durable distributed execution plane


LangChain4j
    =
AI runtime abstraction


PostgreSQL
    =
Durable orchestration state


OpenTelemetry
    =
Observability plane
```

Never collapse these responsibilities into one framework or module.

---

# 78. Implementation Instruction to Coding Agent

When implementing this repository:

1. Read this complete `SKILLS.md`.
2. Inspect the latest official documentation for dependencies before selecting versions.
3. Do not assume examples in this document match a newer library API exactly.
4. Prefer stable releases.
5. Reuse existing LangChain4j agentic/A2A/MCP functionality wherever appropriate.
6. Do not modify JobRunr internals.
7. Keep orchestration state outside JobRunr tables.
8. Keep transport adapters separate from orchestration.
9. Compile agentic patterns into the common execution representation.
10. Persist all state required to recover after JVM or Kubernetes pod termination.
11. Propagate OpenTelemetry context across every asynchronous boundary.
12. Validate YAML before execution.
13. Add tests with every implementation phase.
14. Run the complete test suite after every module-level milestone.
15. Keep `./mvnw clean verify` passing.

Do not generate placeholder implementations merely to satisfy compilation.

Every implemented feature must include meaningful tests.

---

# 79. Required Build

The repository must support:

```bash
./mvnw clean verify
```

Local infrastructure:

```bash
docker compose up -d
```

Application:

```bash
./mvnw spring-boot:run -pl orchestrator-app
```

The README must provide an end-to-end example demonstrating:

```text
YAML
 ↓
Validation
 ↓
Compilation
 ↓
JobRunr
 ↓
LangChain4j
 ↓
Agent / RAG / MCP / A2A
 ↓
Result
```

and demonstrate the same execution through both GraphQL and A2A.
