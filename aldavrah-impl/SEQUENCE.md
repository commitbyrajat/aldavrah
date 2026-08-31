# Aldavrah Impl Agentic Workflow Sequences

This document analyzes the workflow YAMLs in `src/main/resources/workflows` and maps each pattern to the end-to-end Aldavrah request path.

The six workflow YAMLs are:

| YAML | `metadata.name` | `spec.pattern` | Main coordination primitive |
| --- | --- | --- | --- |
| `sme-overdraft-bdi.yaml` | `sme-overdraft-bdi` | `bdi` | Beliefs, desires, intentions, plan, execution loop |
| `sme-overdraft-blackboard.yaml` | `sme-overdraft-blackboard` | `blackboard` | Shared board fields and contributor writes |
| `sme-overdraft-debate.yaml` | `sme-overdraft-debate` | `debate` | Opposing stances, rebuttal rounds, moderator decision |
| `sme-overdraft-goap.yaml` | `sme-overdraft-goap` | `goap` | World state, goals, actions, preconditions, effects |
| `sme-overdraft-p2p.yaml` | `sme-overdraft-p2p` | `p2p` | Peer mesh, topic routing, quorum consensus |
| `sme-overdraft-voting.yaml` | `sme-overdraft-voting` | `voting` | Proposals, weighted voters, decision threshold |

## End-To-End GraphQL Lifecycle

All six pattern YAMLs can be published to the GraphQL endpoint, listed as active workflows, queried by `agentId`, executed by processor, and polled by `threadId`.

This is the current request path implemented by `WorkflowGraphQlService`, `AgentRegistryRepository`, `AldavrahJobRunr`, `AgentQueryProcessor`, and `AgentQueryRepository`.

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Enquer as aldavrah-enquer GraphQL
    participant Validator as AgentYamlValidator
    participant AgentDB as Postgres agentdb
    participant JobRunr as JobRunr tables
    participant Processor as aldavrah-processor
    participant LLM as agentgateway / LiteLLM / OpenAI
    participant ResponseDB as thread_responses
    participant Grafana as Grafana / Prometheus / Tempo

    Client->>Enquer: mutation publishAgentYaml(yaml, sourcePath)
    Enquer->>Validator: validate apiVersion, kind, metadata, spec.pattern, patternConfig
    Validator-->>Enquer: AgentYamlDocument(name, version, pattern, spec, patternConfig)
    Enquer->>AgentDB: upsert agent_documents(name, version, raw_yaml, document_json, status=ACTIVE)
    Enquer->>AgentDB: replace agent_document_resources and dependencies from spec.agents/spec.rag/spec.nodes
    AgentDB-->>Enquer: agentId
    Enquer-->>Client: AgentPublication(agentId, name, version, pattern, ACTIVE)

    Client->>Enquer: query agenticWorkflows
    Enquer->>AgentDB: select ACTIVE agent_documents
    AgentDB-->>Enquer: agentId, name, version, pattern, status
    Enquer-->>Client: active workflow list

    Client->>Enquer: mutation submitAgentQuery(agentId, query) with traceparent
    Enquer->>AgentDB: verify active agent_documents row
    Enquer->>AgentDB: insert agent_threads(status=QUEUED, query, traceparent)
    Enquer->>JobRunr: enqueue AgentQueryProcessingJob.process(threadId)
    Enquer->>AgentDB: update agent_threads(status=SCHEDULED, jobId)
    Enquer-->>Client: AgentThread(threadId, status=SCHEDULED, jobId)

    JobRunr-->>Processor: pick scheduled agent-query job
    Processor->>AgentDB: update agent_threads(status=RUNNING) and load active YAML
    Processor->>LLM: chat(prompt contains agentId, workflow name, version, pattern, raw YAML, user query)
    LLM-->>Processor: generated response
    Processor->>ResponseDB: upsert thread_responses(threadId, response_text, response_json)
    Processor->>AgentDB: update agent_threads(status=COMPLETED)

    Client->>Enquer: query agentThread(threadId)
    Enquer->>AgentDB: select thread plus thread_responses
    Enquer-->>Client: AgentThread(status=COMPLETED, response)

    Enquer-->>Grafana: OTLP traces and Prometheus metrics
    Processor-->>Grafana: OTLP traces and Prometheus metrics
    LLM-->>Grafana: gateway/LiteLLM metrics and traces when enabled
```

### Current Implementation Boundary

There are two execution paths:

| Path | Trigger | Current behavior |
| --- | --- | --- |
| Workflow submission | `enqueuePortfolioWorkflow` | Executes the BDI workflow through `AldavrahBdiWorkflowInvocationService`, calls Qdrant, calls the OpenAI-compatible LLM endpoint, writes workflow result. |
| Published agent query | `publishAgentYaml` then `submitAgentQuery` | Works for all six YAMLs, but processor currently loads the active YAML and asks the LLM to answer using the YAML. It does not yet dispatch blackboard/debate/GOAP/P2P/voting to separate typed pattern engines. |

## Shared Resource Mapping

Every workflow references the same RAG document:

```yaml
rag:
  market:
    ref: sme-overdraft-journey
```

That maps to `src/main/resources/rag/sme-overdraft-journey.yaml`:

```mermaid
sequenceDiagram
    autonumber
    participant Pattern as Pattern Runtime
    participant RAG as sme-overdraft-journey
    participant Qdrant as Qdrant collection sme_overdraft_journey
    participant LLM as Query transformer / reranker model

    Pattern->>RAG: use spec.rag.market.ref = sme-overdraft-journey
    RAG->>LLM: transform query when queryTransformer.type = llm
    RAG->>Qdrant: retrieve topK=12 from collection sme_overdraft_journey
    Qdrant-->>RAG: candidate passages
    RAG->>RAG: reciprocal-rank-fusion
    RAG->>LLM: rerank when reranker.model = configurable
    RAG-->>Pattern: finalTopK=6 market context
```

The BDI workflow references `sme-overdraft-advisor`; the other pattern YAMLs reference role-specific agents such as `portfolio-risk-analyst`, `portfolio-growth-advocate`, `portfolio-liquidity-analyst`, and `sme-overdraft-goap-planner`. In the current repository, `sme-overdraft-advisor.yaml` exists as the concrete agent resource; the role-specific agent references are preserved as YAML dependencies in `agent_document_resources`.

## BDI: `sme-overdraft-bdi.yaml`

BDI is centered on a single agent that forms beliefs, selects desires by priority, turns them into intentions, plans with GOAP, and iterates until a goal is satisfied.

YAML anchors:

| YAML field | Runtime meaning |
| --- | --- |
| `spec.pattern: bdi` | Selects BDI semantics. The current workflow execution service rejects non-BDI workflows. |
| `spec.agents.advisor.ref: sme-overdraft-advisor` | Loads `agents/sme-overdraft-advisor.yaml`. |
| `spec.rag.market.ref: sme-overdraft-journey` | Loads `rag/sme-overdraft-journey.yaml` and retrieves from Qdrant. |
| `patternConfig.beliefs.sources` | Builds beliefs from `portfolio`, `riskProfile`, `constraints`, and RAG. |
| `patternConfig.desires` | Candidate objectives with priorities 100, 90, and 80. |
| `intentionSelection.strategy: priority` | Selects the highest-priority desires. |
| `intentionSelection.maxActiveIntentions: 2` | Keeps two active intentions. |
| `planning.strategy: goap` and `maxPlanDepth: 5` | Uses planning semantics to form actions. |
| `execution.maxIterations: 8` | Bounds the advisory loop. |
| `execution.stopWhen.type: goal-satisfied` | Stops when the goal is satisfied. |

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Enquer as GraphQL enqueuePortfolioWorkflow
    participant MetadataDB as Postgres metadata DB
    participant JobRunr as JobRunr
    participant Processor as WorkflowProcessor
    participant BDI as AldavrahBdiWorkflowInvocationService
    participant Qdrant as Qdrant sme_overdraft_journey
    participant Agent as sme-overdraft-advisor
    participant LLM as agentgateway / LiteLLM / OpenAI

    Client->>Enquer: enqueuePortfolioWorkflow(workflowYaml=sme-overdraft-bdi, ragYaml, agentYaml)
    Enquer->>MetadataDB: insert workflow request with YAML payloads and traceparent
    Enquer->>JobRunr: enqueue WorkflowProcessingJob.process(requestId)
    Enquer-->>Client: WorkflowRequest(status=SCHEDULED, jobId)

    JobRunr-->>Processor: run WorkflowProcessingJob
    Processor->>MetadataDB: mark RUNNING and load workflow/rag/agent YAMLs
    Processor->>Qdrant: index seed SME overdraft journey knowledge
    Processor->>BDI: invokeWorkflow(name=sme-overdraft-bdi, input portfolio/riskProfile/constraints)

    BDI->>BDI: assert spec.pattern == bdi
    BDI->>Agent: resolve patternConfig.agent=advisor -> spec.agents.advisor.ref=sme-overdraft-advisor
    BDI->>BDI: collect beliefs from input keys portfolio, riskProfile, constraints
    BDI->>Qdrant: retrieve market context via spec.rag.market.ref=sme-overdraft-journey
    Qdrant-->>BDI: market context
    BDI->>BDI: sort desires by priority and select maxActiveIntentions=2
    BDI->>BDI: build GOAP-style plan with maxPlanDepth=5
    BDI->>LLM: chat(systemPrompt + beliefs + selected intentions + RAG context)
    LLM-->>BDI: recommendation
    BDI->>JobRunr: enqueue workflow checkpoint
    BDI-->>Processor: InvocationResult(recommendation, selectedDesires, ragContext, jobId)
    Processor->>MetadataDB: mark COMPLETED with result JSON
```

## Blackboard: `sme-overdraft-blackboard.yaml`

Blackboard coordination is centered on a shared board. Specialists contribute partial facts or recommendations to named fields, and arbitration chooses the best complete board state.

YAML anchors:

| YAML field | Runtime meaning |
| --- | --- |
| `spec.pattern: blackboard` | Selects shared-board coordination. |
| `agents.risk/liquidity/allocator` | Contributors that write different board fields. |
| `patternConfig.board: sme-overdraft-advisory-board` | Shared workspace. |
| `contributors[].writes` | Field ownership: `concentrationRisk`, `liquidityBuffer`, `rebalancePlan`. |
| `arbitration.strategy: freshest-highest-confidence` | Prefer recent high-confidence entries. |
| `confidenceThreshold: 0.7` | Minimum confidence for accepted board entries. |
| `stopWhen.type: fields-complete` | Stop only after all required fields are present. |

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Enquer as GraphQL
    participant AgentDB as agentdb
    participant JobRunr as JobRunr
    participant Processor as AgentQueryProcessor
    participant Board as sme-overdraft-advisory-board
    participant Risk as portfolio-risk-analyst
    participant Liquidity as portfolio-liquidity-analyst
    participant Allocator as portfolio-allocation-analyst
    participant LLM as agentgateway / LiteLLM / OpenAI

    Client->>Enquer: publishAgentYaml(sme-overdraft-blackboard.yaml)
    Enquer->>AgentDB: store raw YAML, document_json, resources for risk/liquidity/allocator and RAG
    Enquer-->>Client: agentId
    Client->>Enquer: submitAgentQuery(agentId, query)
    Enquer->>AgentDB: create agent_threads row
    Enquer->>JobRunr: enqueue AgentQueryProcessingJob(threadId)
    Enquer-->>Client: threadId

    JobRunr-->>Processor: pick threadId
    Processor->>AgentDB: load active sme-overdraft-blackboard YAML and mark RUNNING
    Processor->>LLM: current implementation prompt(raw YAML + query)
    Note over Processor,LLM: Typed blackboard engine would execute the next steps explicitly.

    par Contributor writes
        Board->>Risk: ask for concentrationRisk
        Risk-->>Board: write concentrationRisk with confidence
    and
        Board->>Liquidity: ask for liquidityBuffer
        Liquidity-->>Board: write liquidityBuffer with confidence
    and
        Board->>Allocator: ask for rebalancePlan
        Allocator-->>Board: write rebalancePlan with confidence
    end
    Board->>Board: apply freshest-highest-confidence arbitration, threshold 0.7
    Board->>Board: check fields-complete for concentrationRisk, liquidityBuffer, rebalancePlan
    Board-->>Processor: synthesized portfolio advice
    Processor->>AgentDB: write thread_responses and mark COMPLETED
```

## Debate: `sme-overdraft-debate.yaml`

Debate coordination uses adversarial roles. The bull agent argues for risk-adjusted growth, the bear agent argues for drawdown and concentration control, and the moderator decides using explicit criteria.

YAML anchors:

| YAML field | Runtime meaning |
| --- | --- |
| `spec.pattern: debate` | Selects adversarial multi-agent review. |
| `participants[].stance` | Defines the role bias for bull and bear agents. |
| `rounds.max: 3` | Limits debate to three rounds. |
| `rounds.rebuttals: true` | Allows each side to respond to the other. |
| `moderation.agent: moderator` | Uses `sme-overdraft-debate-moderator` for final synthesis. |
| `decisionCriteria` | Moderator evaluates concentration risk, liquidity, volatility, and tax awareness. |

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Enquer as GraphQL
    participant AgentDB as agentdb
    participant JobRunr as JobRunr
    participant Processor as AgentQueryProcessor
    participant Bull as portfolio-growth-advocate
    participant Bear as portfolio-risk-advocate
    participant Moderator as sme-overdraft-debate-moderator
    participant LLM as agentgateway / LiteLLM / OpenAI

    Client->>Enquer: publishAgentYaml(sme-overdraft-debate.yaml)
    Enquer->>AgentDB: validate and store participants, moderator, RAG dependency
    Enquer-->>Client: agentId
    Client->>Enquer: submitAgentQuery(agentId, query)
    Enquer->>JobRunr: enqueue AgentQueryProcessingJob(threadId)
    Enquer-->>Client: threadId

    JobRunr-->>Processor: pick threadId
    Processor->>AgentDB: mark RUNNING and load raw YAML
    Processor->>LLM: current implementation prompt(raw YAML + query)
    Note over Processor,LLM: Typed debate engine would execute the round protocol below.

    loop round 1..3 from patternConfig.rounds.max
        Processor->>Bull: argue stance=maximize-risk-adjusted-growth
        Bull-->>Processor: growth case
        Processor->>Bear: argue stance=minimize-drawdown-and-concentration
        Bear-->>Processor: risk case
        alt rebuttals enabled
            Processor->>Bull: rebut bear argument
            Bull-->>Processor: rebuttal
            Processor->>Bear: rebut bull argument
            Bear-->>Processor: rebuttal
        end
    end
    Processor->>Moderator: decide using concentration-risk, liquidity, expected-volatility, tax-awareness
    Moderator-->>Processor: final recommendation
    Processor->>AgentDB: write thread_responses and mark COMPLETED
```

## GOAP: `sme-overdraft-goap.yaml`

GOAP is action planning over state. It starts with a world state, chooses goals by priority, finds actions whose preconditions match, applies effects, and evaluates the resulting plan.

YAML anchors:

| YAML field | Runtime meaning |
| --- | --- |
| `spec.pattern: goap` | Selects goal-oriented action planning. |
| `worldState` | Initial facts: concentration risk high, liquidity adequate, no trade authority. |
| `goals[]` | Desired state changes, prioritized. |
| `actions[]` | Planning operators with preconditions and effects. |
| `analyze-overweight-holdings` | Converts `concentrationRisk: high` into `riskDriversKnown: true`. |
| `recommend-staged-rebalance` | Converts known risk drivers into `concentrationRisk: moderate`. |
| `planner.maxDepth: 5` | Bounds search depth. |

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Enquer as GraphQL
    participant AgentDB as agentdb
    participant JobRunr as JobRunr
    participant Processor as AgentQueryProcessor
    participant Planner as sme-overdraft-goap-planner
    participant Evaluator as portfolio-plan-evaluator
    participant RAG as sme-overdraft-journey / Qdrant
    participant LLM as agentgateway / LiteLLM / OpenAI

    Client->>Enquer: publishAgentYaml(sme-overdraft-goap.yaml)
    Enquer->>AgentDB: validate goals/actions and store active workflow
    Client->>Enquer: submitAgentQuery(agentId, query)
    Enquer->>JobRunr: enqueue AgentQueryProcessingJob(threadId)

    JobRunr-->>Processor: pick threadId
    Processor->>AgentDB: mark RUNNING and load YAML
    Processor->>LLM: current implementation prompt(raw YAML + query)
    Note over Processor,LLM: Typed GOAP engine would execute the plan search below.

    Processor->>Planner: load worldState concentrationRisk=high, liquidityBuffer=adequate, tradeAuthority=false
    Planner->>Planner: choose highest-priority goal reduce-concentration-risk
    Planner->>Planner: find action analyze-overweight-holdings because concentrationRisk=high
    Planner->>Planner: apply effect riskDriversKnown=true
    Planner->>Planner: find action recommend-staged-rebalance because riskDriversKnown=true
    Planner->>Planner: apply effect concentrationRisk=moderate
    Planner->>RAG: retrieve market context for plan validation
    RAG-->>Planner: market context
    Planner->>Evaluator: evaluate plan against preserve-liquidity goal and no trade authority
    Evaluator-->>Processor: staged rebalance plan
    Processor->>AgentDB: write thread_responses and mark COMPLETED
```

## P2P: `sme-overdraft-p2p.yaml`

P2P coordination has no central moderator or board. Peers exchange messages in a mesh, each peer owns topics, and the group accepts an answer when quorum is reached.

YAML anchors:

| YAML field | Runtime meaning |
| --- | --- |
| `spec.pattern: p2p` | Selects decentralized peer coordination. |
| `peers[].topics` | Topic ownership: concentration risk, tax impact, liquidity buffer. |
| `protocol.topology: mesh` | Peers can communicate directly. |
| `protocol.consensus: quorum` | Decision requires agreement from enough peers. |
| `protocol.quorum: 2` | At least two peers must agree. |
| `protocol.maxMessages: 12` | Bounds message exchange. |
| `synthesis.strategy: merge-peer-recommendations` | Combines peer recommendations after quorum. |

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Enquer as GraphQL
    participant AgentDB as agentdb
    participant JobRunr as JobRunr
    participant Processor as AgentQueryProcessor
    participant Risk as portfolio-risk-analyst
    participant Tax as portfolio-tax-analyst
    participant Liquidity as portfolio-liquidity-analyst
    participant LLM as agentgateway / LiteLLM / OpenAI

    Client->>Enquer: publishAgentYaml(sme-overdraft-p2p.yaml)
    Enquer->>AgentDB: store peers, mesh protocol, quorum, RAG dependency
    Client->>Enquer: submitAgentQuery(agentId, query)
    Enquer->>JobRunr: enqueue AgentQueryProcessingJob(threadId)

    JobRunr-->>Processor: pick threadId
    Processor->>AgentDB: mark RUNNING and load YAML
    Processor->>LLM: current implementation prompt(raw YAML + query)
    Note over Processor,LLM: Typed P2P engine would execute the mesh protocol below.

    loop up to protocol.maxMessages=12
        Risk->>Tax: share concentration-risk recommendation
        Tax->>Liquidity: share tax-impact constraints
        Liquidity->>Risk: share liquidity-buffer constraints
        Risk-->>Processor: peer vote/recommendation
        Tax-->>Processor: peer vote/recommendation
        Liquidity-->>Processor: peer vote/recommendation
        Processor->>Processor: check quorum >= 2
    end
    Processor->>Processor: merge-peer-recommendations
    Processor->>AgentDB: write thread_responses and mark COMPLETED
```

## Voting: `sme-overdraft-voting.yaml`

Voting coordination evaluates fixed proposals and applies weighted-majority decision logic. Unlike debate, it does not require rebuttal rounds; unlike P2P, it has a central tally.

YAML anchors:

| YAML field | Runtime meaning |
| --- | --- |
| `spec.pattern: voting` | Selects proposal voting. |
| `voters[].weight` | Risk has 0.45, growth has 0.25, liquidity has 0.30. |
| `proposals[]` | Candidate recommendations: staged rebalance, hold with hedge, immediate sector rotation. |
| `decision.strategy: weighted-majority` | Tallies weighted votes. |
| `decision.threshold: 0.60` | Proposal needs at least 60 percent weighted support. |
| `decision.tieBreaker: risk` | Risk voter resolves ties. |

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Enquer as GraphQL
    participant AgentDB as agentdb
    participant JobRunr as JobRunr
    participant Processor as AgentQueryProcessor
    participant Risk as portfolio-risk-analyst weight 0.45
    participant Growth as portfolio-growth-advocate weight 0.25
    participant Liquidity as portfolio-liquidity-analyst weight 0.30
    participant Tally as weighted-majority tally
    participant LLM as agentgateway / LiteLLM / OpenAI

    Client->>Enquer: publishAgentYaml(sme-overdraft-voting.yaml)
    Enquer->>AgentDB: store voters, proposals, decision rule
    Client->>Enquer: submitAgentQuery(agentId, query)
    Enquer->>JobRunr: enqueue AgentQueryProcessingJob(threadId)

    JobRunr-->>Processor: pick threadId
    Processor->>AgentDB: mark RUNNING and load YAML
    Processor->>LLM: current implementation prompt(raw YAML + query)
    Note over Processor,LLM: Typed voting engine would execute the vote below.

    Processor->>Risk: vote among staged-rebalance, hold-with-hedge, immediate-sector-rotation
    Risk-->>Tally: vote * 0.45
    Processor->>Growth: vote among proposals
    Growth-->>Tally: vote * 0.25
    Processor->>Liquidity: vote among proposals
    Liquidity-->>Tally: vote * 0.30
    Tally->>Tally: choose proposal if weighted support >= 0.60
    alt tie
        Tally->>Risk: apply tieBreaker=risk
        Risk-->>Tally: selected proposal
    end
    Tally-->>Processor: winning recommendation
    Processor->>AgentDB: write thread_responses and mark COMPLETED
```

## Pattern Differences

| Pattern | Primary state | Control model | Best fit | Main failure mode |
| --- | --- | --- | --- | --- |
| BDI | Agent mental state: beliefs, desires, intentions | Single agent selects and executes intentions | Adaptive decision-making from changing facts | Intentions can be selected correctly but executed with weak plans if goals are underspecified. |
| Blackboard | Shared board fields | Contributors write to a central workspace | Multi-specialist analysis where partial answers must be merged | Stale or low-confidence board entries can dominate unless arbitration is strict. |
| Debate | Argument transcript | Participants argue and rebut, moderator decides | Reviewing contentious recommendations | Debate can optimize persuasion rather than truth unless moderation criteria are explicit. |
| GOAP | World state and action effects | Planner searches action graph toward goals | Planning when actions, preconditions, and effects are known | Incomplete action models can produce impossible or shallow plans. |
| P2P | Peer messages | Decentralized mesh plus quorum | Distributed specialists with no single controller | Quorum can converge on incomplete advice if peers share insufficient evidence. |
| Voting | Proposal scores | Weighted-majority tally | Choosing among known alternatives | The best answer must already be represented as a proposal. |

## Sources

- LangChain4j agents and observability ecosystem: https://docs.langchain4j.dev/tutorials/agents/
- LangChain4j observability and Micrometer context: https://docs.langchain4j.dev/tutorials/observability/
- Blackboard architecture background: https://en.wikipedia.org/wiki/Blackboard_system
- BDI software model background: https://en.wikipedia.org/wiki/Belief%E2%80%93desire%E2%80%93intention_software_model
- GOAP background: https://en.wikipedia.org/wiki/Goal-oriented_action_planning
