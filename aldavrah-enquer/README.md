# Aldavrah Enquer

`aldavrah-enquer` is the local GraphQL intake service for Aldavrah use-case workflows. It validates AgenticWorkflow YAML, persists active workflow definitions into AgentDB, lists active workflows, accepts an `agentId + query`, creates a JobRunr job, and returns a `threadId` that clients can poll until the processor writes the final response.

Enquer does not call the LLM. LLM access is required by `aldavrah-processor`, because the processor picks the scheduled JobRunr job and executes the agentic workflow through AgentGateway/LiteLLM.

## Prerequisites

- Docker running
- Java 25
- Maven
- `jq`
- `containers/.env` with `OPENAI_API_KEY` and `LITELLM_MASTER_KEY`

## Start Infrastructure

From the workspace root:

```bash
cd containers
docker compose --env-file .env up -d
```

Expected local endpoints:

```text
Enquer GraphQL             http://localhost:8081/graphql
Enquer health              http://localhost:8081/health
Enquer Prometheus metrics  http://localhost:9464/metrics
Processor JobRunr UI       http://localhost:8000/dashboard
Processor metrics          http://localhost:9465/metrics
JobRunr Postgres           localhost:5432/jobrunr
AgentDB Postgres           localhost:5433/agentdb
Qdrant                     http://localhost:6333
AgentGateway OpenAI API    http://localhost:4000/v1
AgentGateway MCP           http://localhost:4000/mcp
Grafana                    http://localhost:3000
```

## Build

Build the framework modules and wrapper apps:

```bash
cd aldavrah
mvn -pl orchestrator-observability,orchestrator-enquer,orchestrator-processor -am install -DskipTests

cd ../aldavrah-enquer
mvn package -DskipTests

cd ../aldavrah-processor
mvn package -DskipTests
```

## Start Enquer

Start enquer in one terminal:

```bash
cd aldavrah-enquer
mvn exec:java
```

Expected log:

```text
aldavrah-enquer GraphQL endpoint listening on http://localhost:8081/graphql
```

Health check:

```bash
curl -sS http://localhost:8081/health
```

Expected:

```json
{"status":"UP"}
```

## Start Processor

Start the processor in another terminal. The processor needs the LiteLLM key because it executes the scheduled agent jobs:

```bash
cd aldavrah-processor
LLM_API_KEY="$(awk -F= '/^LITELLM_MASTER_KEY=/{print $2}' ../containers/.env)" mvn exec:java
```

Expected logs:

```text
Aldavrah processor started
aldavrah-processor JobRunr worker started
```

## Configuration

Default enquer configuration is in `src/main/resources/application.yaml`.

Key properties and environment variables:

```text
aldavrah.persistence.jdbc-url                ALDAVRAH_PERSISTENCE_JDBC_URL          jdbc:postgresql://localhost:5432/jobrunr
aldavrah.persistence.username                ALDAVRAH_PERSISTENCE_USERNAME          jobrunr
aldavrah.persistence.password                ALDAVRAH_PERSISTENCE_PASSWORD          jobrunr
aldavrah.jobrunr.enabled                     ALDAVRAH_JOBRUNR_ENABLED               false
aldavrah.jobrunr.workers                     ALDAVRAH_JOBRUNR_WORKERS               0
aldavrah.jobrunr.micrometer-enabled          ALDAVRAH_JOBRUNR_MICROMETER_ENABLED    true
aldavrah.jobrunr.virtual-threads-enabled     ALDAVRAH_JOBRUNR_VIRTUAL_THREADS_ENABLED true
aldavrah.agentdb.jdbc-url                    ALDAVRAH_AGENTDB_JDBC_URL              jdbc:postgresql://localhost:5433/agentdb
aldavrah.agentdb.username                    ALDAVRAH_AGENTDB_USERNAME              agentdb
aldavrah.agentdb.password                    ALDAVRAH_AGENTDB_PASSWORD              agentdb
aldavrah.telemetry.enabled                   ALDAVRAH_TELEMETRY_ENABLED             true
aldavrah.telemetry.service-name              ALDAVRAH_TELEMETRY_SERVICE_NAME        aldavrah-enquer
aldavrah.telemetry.otlp-endpoint             ALDAVRAH_OTEL_EXPORTER_OTLP_ENDPOINT   http://localhost:4318
aldavrah.telemetry.prometheus-port           ALDAVRAH_PROMETHEUS_PORT               9464
```

Enquer uses JobRunr scheduling APIs but does not run workers locally. Keep `aldavrah.jobrunr.enabled=false` and `workers=0` for enquer; run workers in `aldavrah-processor`.

Log rotation properties:

```text
ALDAVRAH_ENQUER_LOG_DIR
ALDAVRAH_ENQUER_LOG_MAX_FILE_SIZE
ALDAVRAH_ENQUER_LOG_MAX_HISTORY
ALDAVRAH_ENQUER_LOG_TOTAL_SIZE_CAP
ALDAVRAH_ENQUER_LOG_LEVEL
```

Default log file:

```text
aldavrah-enquer/target/logs/aldavrah-enquer.log
```

## Publish SME Workflow YAMLs

From the workspace root:

```bash
for file in \
  aldavrah-impl/src/main/resources/workflows/sme-overdraft-bdi.yaml \
  aldavrah-impl/src/main/resources/workflows/sme-overdraft-blackboard.yaml \
  aldavrah-impl/src/main/resources/workflows/sme-overdraft-debate.yaml \
  aldavrah-impl/src/main/resources/workflows/sme-overdraft-goap.yaml \
  aldavrah-impl/src/main/resources/workflows/sme-overdraft-p2p.yaml \
  aldavrah-impl/src/main/resources/workflows/sme-overdraft-voting.yaml
do
  jq -n \
    --arg sourcePath "${file#aldavrah-impl/src/main/resources/}" \
    --rawfile yaml "$file" \
    '{
      query: "mutation PublishAgentYaml($input: AgentYamlPublicationInput!) { publishAgentYaml(input: $input) { agentId name version pattern status } }",
      variables: { input: { sourcePath: $sourcePath, yaml: $yaml } }
    }' |
  curl -sS -X POST http://localhost:8081/graphql \
    -H 'Content-Type: application/json' \
    --data @- | jq
done
```

Each response should include:

```text
status: ACTIVE
pattern: bdi | blackboard | debate | goap | p2p | voting
agentId: <uuid>
```

Enquer logs should show:

```text
Agent workflow validation started
Agent workflow validation succeeded
Agent workflow persisted stage=ACTIVE
```

## List Active Workflows

```bash
curl -sS -X POST http://localhost:8081/graphql \
  -H 'Content-Type: application/json' \
  --data '{
    "query": "query ActiveWorkflows { agenticWorkflows { agentId name version pattern status } }"
  }' | jq
```

Expected workflow names:

```text
sme-overdraft-bdi
sme-overdraft-blackboard
sme-overdraft-debate
sme-overdraft-goap
sme-overdraft-p2p
sme-overdraft-voting
```

## Submit An Agent Query

This example resolves the voting workflow and submits an SME overdraft execution query:

```bash
AGENT_ID=$(
  curl -sS -X POST http://localhost:8081/graphql \
    -H 'Content-Type: application/json' \
    --data '{"query":"query ActiveWorkflows { agenticWorkflows { agentId name } }"}' |
  jq -r '.data.agenticWorkflows[] | select(.name == "sme-overdraft-voting") | .agentId'
)

THREAD_ID=$(
  jq -n \
    --arg agentId "$AGENT_ID" \
    --arg query "Execute the SME overdraft workflow for mobile 9876543210 and PAN ABCDE1234F. Login is complete, Udyam is captured, and one bank statement PDF is pending. What should happen next?" \
    '{
      query: "mutation SubmitAgentQuery($input: AgentQueryInput!) { submitAgentQuery(input: $input) { threadId agentId status jobId error } }",
      variables: { input: { agentId: $agentId, query: $query } }
    }' |
  curl -sS -X POST http://localhost:8081/graphql \
    -H 'Content-Type: application/json' \
    --data @- |
  jq -r '.data.submitAgentQuery.threadId'
)

echo "$THREAD_ID"
```

Enquer logs should show:

```text
Agent query scheduling requested
Agent query thread persisted stage=QUEUED
Agent query JobRunr job created
Agent query scheduled stage=SCHEDULED
```

## Poll The Thread

```bash
jq -n \
  --arg threadId "$THREAD_ID" \
  '{
    query: "query AgentThread($threadId: ID!) { agentThread(threadId: $threadId) { threadId agentId status jobId response error } }",
    variables: { threadId: $threadId }
  }' |
curl -sS -X POST http://localhost:8081/graphql \
  -H 'Content-Type: application/json' \
  --data @- | jq
```

Poll until `status` is `COMPLETED`.

Processor logs should show:

```text
Agent query processor picked job stage=PICKED
Agent query thread loaded stage=RUNNING
Agent workflow stage plan stage=VOTING_PLAN
Agent query LLM call started stage=LLM_REQUEST
Agent query LLM call completed stage=LLM_RESPONSE
Agent query memory updated stage=MEMORY_UPDATED
Agent query response persistence started stage=THREAD_RESPONSE_PERSIST
Agent query job completed stage=COMPLETED
```

For the other workflows, the processor emits `BDI_PLAN`, `BLACKBOARD_PLAN`, `DEBATE_PLAN`, `GOAP_PLAN`, and `P2P_PLAN`.

## Verify Database State

Active workflow documents:

```bash
psql postgresql://agentdb:agentdb@localhost:5433/agentdb \
  -x -c "select id, name, version, pattern, status, updated_at from agent_documents order by updated_at desc limit 10"
```

Agent threads:

```bash
psql postgresql://agentdb:agentdb@localhost:5433/agentdb \
  -x -c "select id, agent_id, status, job_id, left(error, 300) as error, updated_at from agent_threads order by updated_at desc limit 10"
```

Thread responses:

```bash
psql postgresql://agentdb:agentdb@localhost:5433/agentdb \
  -x -c "select thread_id, left(response_text, 500) as response, created_at from thread_responses order by created_at desc limit 10"
```

JobRunr jobs:

```bash
psql postgresql://jobrunr:jobrunr@localhost:5432/jobrunr \
  -x -c "select id, state, createdat, updatedat from jobrunr_jobs order by createdat desc limit 10"
```

## Run BDD Verification

The impl BDD tests call the running local enquer GraphQL endpoint. Start containers, enquer, and processor first.

Run the end-to-end SME workflow execution BDD:

```bash
cd aldavrah-impl
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_workflow_graphql_execution.feature
```

Expected result:

```text
1 scenarios (1 passed)
9 steps (9 passed)
```

This BDD publishes all six SME workflow YAMLs, validates and activates them through GraphQL, creates one JobRunr job per workflow, waits for processor completion, and verifies that `thread_responses` contains a persisted response for each thread.

Run the active-workflow query BDD:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/agent_workflow_query.feature
```

Override the GraphQL URL when needed:

```bash
mvn test -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_workflow_graphql_execution.feature \
  -Daldavrah.impl.graphql-url=http://localhost:8081/graphql
```

## Troubleshooting

- If enquer logs do not move, send a GraphQL request to `/graphql`; startup alone has no background activity.
- If publication fails, inspect the YAML for `apiVersion: orchestrator.ai/v1`, `kind: AgenticWorkflow`, `metadata.name`, `metadata.version`, `spec.pattern`, and `spec.patternConfig`.
- If jobs stay `SCHEDULED`, confirm `aldavrah-processor` is running and the JobRunr dashboard shows a live background server.
- If jobs fail because the LLM key is missing, set `LLM_API_KEY` for the processor. For the local LiteLLM bridge, use `LITELLM_MASTER_KEY` from `containers/.env`.
- If workflows are not listed, publish the SME workflow YAMLs first.
- If traces are missing in Grafana/Jaeger, confirm `ALDAVRAH_OTEL_EXPORTER_OTLP_ENDPOINT` points to the collector at `http://localhost:4318` for both enquer and processor.
