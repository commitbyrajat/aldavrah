# SME Overdraft Application

Spring Boot 4 application for SME overdraft facility journeys, with Swagger/OpenAPI and a Docker-based OpenAPI-to-MCP bridge.

## Ports

| Component | URL |
| --- | --- |
| SME API | `http://localhost:8085` |
| OpenAPI JSON | `http://localhost:8085/v3/api-docs` |
| Swagger UI | `http://localhost:8085/swagger-ui.html` |
| MCP server | `http://localhost:8086/mcp` |
| AgentGateway MCP proxy | `http://localhost:4000/mcp` |
| AgentGateway UI | `http://localhost:15000/ui` |

## Run The SME API

```bash
cd sme-overdraft-application
mvn spring-boot:run
```

Verify:

```bash
curl -s http://localhost:8085/v3/api-docs
```

## Run The MCP Bridge

Keep the SME API running on `8085`, then start the OpenAPI-to-MCP Docker bridge on `8086`:

```bash
docker run --rm --name sme-overdraft-openapi-mcp \
  --platform linux/amd64 \
  -p 8086:3100 \
  -e MCP_OPENAPI_SPEC=http://host.docker.internal:8085/v3/api-docs \
  -e MCP_API_BASE_URL=http://host.docker.internal:8085 \
  -e MCP_SERVER_NAME=sme-overdraft-openapi-mcp \
  evilfreelancer/openapi-to-mcp:latest
```

The bridge reads the Spring OpenAPI document from:

```text
http://localhost:8085/v3/api-docs
```

and exposes:

```text
http://localhost:8086/mcp
```

`MCP_INCLUDE_ENDPOINTS` is not required. The bridge includes all OpenAPI paths by default; set it only when you explicitly want to restrict the exported tools.

Restart this container after changing the Spring endpoints or OpenAPI customizers. The bridge loads `/v3/api-docs` at startup.

## Run BDD Tests

Run the overdraft application journey tests:

```bash
cd sme-overdraft-application
mvn test
```

The Docker bridge generates path-derived tool names:

```text
api_overdraft_applications_login
api_overdraft_applications_applicationnumber
api_overdraft_applications_applicationnumber_udyam
api_overdraft_applications_applicationnumber_personal-details
api_overdraft_applications_applicationnumber_bank-statements
api_overdraft_applications_applicationnumber_complete-documents
```

Run the end-to-end Aldavrah MCP BDDs from `../aldavrah-impl` after these services are up: SME API on `8085`, Docker MCP bridge on `8086`, AgentGateway on `4000`, enquer on `8081`, and processor connected to the same JobRunr and agent databases.

```bash
cd ../aldavrah-impl
mvn -Dtest=aldavrah.io.cucumber.AgenticWorkflowCucumberTest \
  -Dcucumber.features=src/test/resources/features/sme_overdraft_mcp_gateway.feature,src/test/resources/features/sme_overdraft_workflow_mcp_execution.feature \
  test
```

Run the full Aldavrah BDD suite:

```bash
cd ../aldavrah-impl
mvn test
```

The app-local `@mcp` Cucumber test still exercises the legacy Maven `mcp` profile and Infobip starter. Use the Docker bridge and `aldavrah-impl` BDDs above for the current MCP execution path.

## Inspect MCP Tools Directly

Direct MCP server:

```bash
curl -s \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":"tools-list","method":"tools/list","params":{}}' \
  http://localhost:8086/mcp
```

Execute login through the Docker MCP bridge:

```bash
curl -s \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":"login-call","method":"tools/call","params":{"name":"api_overdraft_applications_login","arguments":{"mobileNumber":"9876543210","panNumber":"ABCDE1234F"}}}' \
  http://localhost:8086/mcp
```

Use the returned `applicationNumber` to fetch application status:

```bash
curl -s \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":"status-call","method":"tools/call","params":{"name":"api_overdraft_applications_applicationnumber","arguments":{"applicationNumber":"ODF-4ED19F0B88"}}}' \
  http://localhost:8086/mcp
```

AgentGateway MCP proxy needs an initialized MCP session:

```bash
curl -s -D /tmp/sme-mcp-headers.txt -o /tmp/sme-mcp-init.json \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":"initialize","method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"manual-check","version":"1.0.0"}}}' \
  http://localhost:4000/mcp
```

Use the returned `mcp-session-id` header:

```bash
curl -s \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -H "mcp-session-id: $(awk -F': ' 'tolower($1)==\"mcp-session-id\" {print $2}' /tmp/sme-mcp-headers.txt | tr -d '\r')" \
  -d '{"jsonrpc":"2.0","id":"tools-list","method":"tools/list","params":{}}' \
  http://localhost:4000/mcp
```

## Restart AgentGateway

AgentGateway is configured in `../containers/docker/agentgateway/config.yaml` to route to:

```text
http://host.docker.internal:8086/mcp
```

Restart it after changing the config:

```bash
cd ../containers
docker compose -f docker-compose.yaml up -d agentgateway
```

Verify:

```bash
docker ps --filter name=aldavrah-impl-agentgateway --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'
curl -s -o /tmp/agentgateway-ui.html -w '%{http_code}' http://localhost:15000/ui
docker logs --tail=120 aldavrah-impl-agentgateway
```
