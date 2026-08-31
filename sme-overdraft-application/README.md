# SME Overdraft Application

Spring Boot 4 application for SME overdraft facility journeys, with Swagger/OpenAPI and an optional Infobip OpenAPI MCP adapter profile.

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

## Run The MCP Adapter

Keep the SME API running on `8085`, then start a second process with the `mcp` Maven and Spring profiles:

```bash
cd sme-overdraft-application
mvn spring-boot:run -Pmcp -Dspring-boot.run.arguments=--spring.profiles.active=mcp
```

The MCP adapter reads:

```text
http://localhost:8085/v3/api-docs
```

and exposes:

```text
http://localhost:8086/mcp
```

## Run BDD Tests

Run the overdraft application journey tests:

```bash
cd sme-overdraft-application
mvn test
```

Run only the OpenAPI MCP inspection test. The SME API must already be running on `8085`.

```bash
cd sme-overdraft-application
mvn test -Pmcp -Dspring.profiles.active=mcp -Dcucumber.filter.tags=@mcp
```

The MCP BDD verifies that the generated tool list includes:

```text
login
getapplication
provideudyam
providepersonaldetails
uploadbankstatement
completedocuments
```

## Inspect MCP Tools Directly

Direct MCP server:

```bash
curl -s \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":"tools-list","method":"tools/list","params":{}}' \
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
