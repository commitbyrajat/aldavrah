# aldavrah-impl BDD

`aldavrah-impl` is the use-case project for exercising Aldavrah through the local enquer GraphQL endpoint.

## Prerequisites

Start the local stack and JVM apps before running the GraphQL BDD tests:

```bash
cd ../containers
docker compose --env-file .env up -d
```

Start `aldavrah-enquer` so GraphQL is available at:

```text
http://localhost:8081/graphql
```

For query execution, also start `aldavrah-processor`; it must be connected to the same Postgres JobRunr database and agent database.

Health check:

```bash
curl -sS http://localhost:8081/health
```

Expected:

```json
{"status":"UP"}
```

## Endpoint Override

The BDD tests default to `http://localhost:8081/graphql`.

Override when needed:

```bash
-Daldavrah.impl.graphql-url=http://localhost:8081/graphql
```

or:

```bash
export ALDAVRAH_IMPL_GRAPHQL_URL=http://localhost:8081/graphql
```

## Publish Agent YAMLs

Run all GraphQL YAML publication scenarios. Each scenario publishes the SME overdraft workflow YAML, verifies the normalized agent database rows, submits a query for the published agent, and polls until the processor completes the JobRunr job:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_yaml_publication.feature
```

Run individual agent publication scenarios:

These commands require both `aldavrah-enquer` and `aldavrah-processor` to be running. Processor and enquer runtime logs rotate under each app's `target/logs` directory by default:

```text
../aldavrah-enquer/target/logs/aldavrah-enquer.log
../aldavrah-processor/target/logs/aldavrah-processor.log
```

For forced rollover during local testing, start the processor with:

```bash
mvn exec:java -Daldavrah.processor.log-max-file-size=10KB
```

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_yaml_publication.feature \
  -Dcucumber.filter.name="Publish blackboard agent YAML"
```

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_yaml_publication.feature \
  -Dcucumber.filter.name="Publish debate agent YAML"
```

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_yaml_publication.feature \
  -Dcucumber.filter.name="Publish GOAP agent YAML"
```

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_yaml_publication.feature \
  -Dcucumber.filter.name="Publish P2P agent YAML"
```

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_yaml_publication.feature \
  -Dcucumber.filter.name="Publish voting agent YAML"
```

## Execute Agent Query Workflow

This scenario calls the running GraphQL endpoint, publishes all active SME overdraft agent YAMLs, lists them, submits a query for the `sme-overdraft-voting` workflow, and polls the generated thread response:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_workflow_query.feature
```

Expected:

```text
1 scenarios (1 passed)
7 steps (7 passed)
```

## Execute All SME Workflows Through GraphQL

This end-to-end scenario publishes every updated SME overdraft workflow YAML through the live enquer GraphQL endpoint, verifies GraphQL validation and `ACTIVE` persistence, submits one execution query per workflow, confirms JobRunr job creation, waits for the processor to execute each agent, and checks `thread_responses` in `agentdb`:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_workflow_graphql_execution.feature
```

This test requires the local `aldavrah-enquer` and `aldavrah-processor` JVMs to be running against the same containers. Enquer logs should show validation and scheduling stages; processor logs should show `PICKED`, `RUNNING`, `LLM_REQUEST`, `LLM_RESPONSE`, `MEMORY_UPDATED`, `THREAD_RESPONSE_PERSIST`, and `COMPLETED`.

## Test AgentGateway MCP

This scenario calls the real AgentGateway MCP endpoint, initializes an MCP session, and verifies that the `sme-overdraft-openapi-mcp` server exposes the overdraft API tools:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_mcp_gateway.feature
```

Expected tools:

```text
api_overdraft_applications_login
api_overdraft_applications_applicationnumber
api_overdraft_applications_applicationnumber_udyam
api_overdraft_applications_applicationnumber_personal-details
api_overdraft_applications_applicationnumber_bank-statements
api_overdraft_applications_applicationnumber_complete-documents
```

Override the AgentGateway MCP URL when needed:

```bash
-Daldavrah.impl.agentgateway-mcp-url=http://localhost:4000/mcp
```

## Execute BDI Workflow

Run the SME overdraft BDI workflow BDD scenarios:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_bdi_workflow.feature
```

BDI test logs are written to `target/logs/aldavrah-impl-bdd.log` and rotate by size and date.
Defaults are `5MB` per file, `14` days of history, and `100MB` total cap.

Override rotation settings:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_bdi_workflow.feature \
  -Daldavrah.impl.log-dir=target/logs \
  -Daldavrah.impl.log-max-file-size=5MB \
  -Daldavrah.impl.log-max-history=14 \
  -Daldavrah.impl.log-total-size-cap=100MB
```

Run only the `sme-overdraft-bdi.yaml` validation and execution scenario:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_bdi_workflow.feature \
  -Dcucumber.filter.name="Validate and execute the SME overdraft BDI workflow resource"
```

Run the BDI workflow through the local GraphQL endpoint and verify Qdrant RAG indexing:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_bdi_workflow.feature \
  -Dcucumber.filter.name="Execute the SME overdraft BDI workflow through GraphQL with Qdrant RAG"
```

## Test Agent Memory

The memory scenarios verify that `workflows/sme-overdraft-bdi.yaml` resolves the `sme-overdraft-advisor` agent, honors its `memory.type: postgres` setting, persists LangChain4j chat memory in `agentdb`, and reuses the first workflow turn. For the GraphQL path, the client does not pass a `memoryId`; the processor derives the memory scope from the published `agentId`.

The feature contains two checks:

- a deterministic workflow-memory check that verifies the second BDI prompt contains the first turn from Postgres memory
- a real GraphQL and LLM-backed follow-up check that publishes `sme-overdraft-bdi.yaml`, submits two query jobs for the same `agentId`, waits for the processor to complete both jobs, and verifies the second response remembers the overdraft application number and pending bank statement

It requires the local containers to be running because the test writes to `agentdb-postgres` and indexes/retrieves context from Qdrant:

```bash
cd ../containers
docker compose --env-file .env up -d
cd ../aldavrah-impl
```

Run all memory BDD scenarios:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_bdi_memory.feature
```

Expected:

```text
2 scenarios (2 passed)
16 steps (16 passed)
```

Run only the real follow-up response scenario:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_bdi_memory.feature \
  -Dcucumber.filter.name="SME overdraft advisor answers a follow-up question through GraphQL using agent memory"
```

Expected:

```text
1 scenarios (1 passed)
8 steps (8 passed)
```

Verify persisted memory rows directly:

```bash
docker exec aldavrah-impl-agentdb-postgres psql -U agentdb -d agentdb \
  -c "select memory_id, jsonb_array_length(messages_json) as messages from agent_memory_threads order by updated_at desc limit 5;"
```

The deterministic BDI scenario creates a unique `sme-overdraft-bdi-memory-bdd-*` memory id. The GraphQL scenario uses the published `agentId` as the memory id and should persist `4` messages after two processor-executed agent turns.

## Full Cucumber Suite

Run all Cucumber features:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest
```

The `agent_yaml_publication.feature`, `agent_workflow_query.feature`, and `sme_overdraft_workflow_graphql_execution.feature` use the local GraphQL endpoint. `sme_overdraft_mcp_gateway.feature` verifies the AgentGateway MCP route. `sme_overdraft_bdi_workflow.feature` exercises direct framework workflow execution and GraphQL BDI execution for the SME overdraft BDI workflow. `sme_overdraft_bdi_memory.feature` verifies persistent Postgres-backed agent memory.
