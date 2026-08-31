# Observability

OpenTelemetry is the observability plane. Trace context must be captured before enqueueing durable jobs and restored inside workers.

Prompt and response capture defaults to disabled. Sensitive payloads and credentials must not be exported automatically.

## Prometheus Metrics

Aldavrah exposes a framework-managed Micrometer Prometheus scrape endpoint when `aldavrah.telemetry.prometheus-enabled=true`.

| Property | Environment variable | Default |
| --- | --- | --- |
| `aldavrah.telemetry.prometheus-enabled` | `ALDAVRAH_PROMETHEUS_ENABLED` | `true` |
| `aldavrah.telemetry.prometheus-port` | `ALDAVRAH_PROMETHEUS_PORT` | `9464` |
| `aldavrah.telemetry.prometheus-path` | `ALDAVRAH_PROMETHEUS_PATH` | `/metrics` |
| `aldavrah.jobrunr.micrometer-enabled` | `ALDAVRAH_JOBRUNR_MICROMETER_ENABLED` | `true` |
| `aldavrah.jobrunr.virtual-threads-enabled` | `ALDAVRAH_JOBRUNR_VIRTUAL_THREADS_ENABLED` | `true` |
| `aldavrah.telemetry.langchain4j-micrometer-enabled` | `ALDAVRAH_LANGCHAIN4J_MICROMETER_ENABLED` | `true` |

Local use-case defaults:

| App | Scrape URL |
| --- | --- |
| `aldavrah-enquer` | `http://localhost:9464/metrics` |
| `aldavrah-processor` | `http://localhost:9465/metrics` |
| `aldavrah-impl` | `http://localhost:9466/metrics` |

JobRunr Micrometer integration is attached to the same registry for both scheduler-only and worker runtimes. LangChain4j Micrometer metrics are attached through `langchain4j-micrometer-metrics` when chat models are created with full `AldavrahProperties`.
