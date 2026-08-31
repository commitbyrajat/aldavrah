package io.aldavrah.orchestrator.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record AldavrahProperties(
        Persistence persistence,
        JobRunr jobrunr,
        Llm llm,
        Memory memory,
        Rag rag,
        Telemetry telemetry,
        Resources resources,
        AgentDb agentDb
) {
    private static final Pattern PLACEHOLDER = Pattern.compile("^\\$\\{([^:}]+):([^}]*)}$");

    public AldavrahProperties {
        persistence = Objects.requireNonNullElseGet(persistence, Persistence::defaults);
        jobrunr = Objects.requireNonNullElseGet(jobrunr, JobRunr::defaults);
        llm = Objects.requireNonNullElseGet(llm, Llm::defaults);
        memory = Objects.requireNonNullElseGet(memory, Memory::defaults);
        rag = Objects.requireNonNullElseGet(rag, Rag::defaults);
        telemetry = Objects.requireNonNullElseGet(telemetry, Telemetry::defaults);
        resources = Objects.requireNonNullElseGet(resources, Resources::defaults);
        agentDb = Objects.requireNonNullElseGet(agentDb, AgentDb::defaults);
    }

    public static AldavrahProperties fromEnvironment() {
        return from(Map.of(), System.getenv(), System.getProperties());
    }

    public static AldavrahProperties fromClasspathApplicationYaml() {
        try (InputStream input = AldavrahProperties.class.getResourceAsStream("/application.yaml")) {
            if (input == null) {
                return fromEnvironment();
            }
            return fromYaml(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read classpath:/application.yaml", e);
        }
    }

    public static AldavrahProperties fromYaml(String yaml) {
        return from(flattenYaml(yaml), System.getenv(), System.getProperties());
    }

    public static AldavrahProperties from(Map<String, String> configured, Map<String, String> env, Properties system) {
        Resolver resolver = new Resolver(configured, env, system);
        Persistence persistence = new Persistence(
                resolver.value("aldavrah.persistence.type", "ALDAVRAH_PERSISTENCE_TYPE", "postgres"),
                resolver.value("aldavrah.persistence.jdbc-url", "ALDAVRAH_PERSISTENCE_JDBC_URL", "ALDAVRAH_JDBC_URL",
                        "jdbc:postgresql://localhost:5432/jobrunr"),
                resolver.value("aldavrah.persistence.username", "ALDAVRAH_PERSISTENCE_USERNAME", "ALDAVRAH_DB_USER",
                        "jobrunr"),
                resolver.value("aldavrah.persistence.password", "ALDAVRAH_PERSISTENCE_PASSWORD", "ALDAVRAH_DB_PASSWORD",
                        "jobrunr"));
        JobRunr jobrunr = new JobRunr(
                resolver.bool("aldavrah.jobrunr.enabled", "ALDAVRAH_JOBRUNR_ENABLED", true),
                resolver.integer("aldavrah.jobrunr.workers", "ALDAVRAH_JOBRUNR_WORKERS", 4),
                resolver.bool("aldavrah.jobrunr.dashboard-enabled", "ALDAVRAH_JOBRUNR_DASHBOARD_ENABLED", false),
                resolver.integer("aldavrah.jobrunr.dashboard-port", "ALDAVRAH_JOBRUNR_DASHBOARD_PORT", 8000),
                resolver.bool("aldavrah.jobrunr.micrometer-enabled", "ALDAVRAH_JOBRUNR_MICROMETER_ENABLED", true),
                resolver.bool("aldavrah.jobrunr.virtual-threads-enabled",
                        "ALDAVRAH_JOBRUNR_VIRTUAL_THREADS_ENABLED", true));
        Llm llm = new Llm(
                resolver.value("aldavrah.llm.provider", "LLM_PROVIDER", "ALDAVRAH_LLM_PROVIDER", "openai-compatible"),
                resolver.value("aldavrah.llm.api-host", "LLM_API_HOST", "ALDAVRAH_LLM_API_HOST", ""),
                resolver.value("aldavrah.llm.api-key", "LLM_API_KEY", "OPENAI_API_KEY", ""),
                resolver.value("aldavrah.llm.model", "LLM_MODEL", "ALDAVRAH_MODEL_NAME", "gpt-5-mini"),
                resolver.bool("aldavrah.llm.log-requests", "ALDAVRAH_LLM_LOG_REQUESTS", false),
                resolver.bool("aldavrah.llm.log-responses", "ALDAVRAH_LLM_LOG_RESPONSES", false));
        Memory memory = new Memory(resolver.value("aldavrah.memory.type", "ALDAVRAH_MEMORY_TYPE", "postgres"));
        Rag rag = new Rag(
                resolver.value("aldavrah.rag.provider", "ALDAVRAH_RAG_PROVIDER", "qdrant"),
                new Qdrant(
                        resolver.value("aldavrah.rag.qdrant.url", "ALDAVRAH_QDRANT_URL", "http://localhost:6333"),
                        resolver.integer("aldavrah.rag.qdrant.grpc-port", "ALDAVRAH_QDRANT_GRPC_PORT", 6334),
                        resolver.value("aldavrah.rag.qdrant.collection", "ALDAVRAH_QDRANT_COLLECTION", "market_research"),
                        resolver.integer("aldavrah.rag.qdrant.vector-size", "ALDAVRAH_QDRANT_VECTOR_SIZE", 4)));
        Telemetry telemetry = new Telemetry(
                resolver.bool("aldavrah.telemetry.enabled", "ALDAVRAH_TELEMETRY_ENABLED", true),
                resolver.value("aldavrah.telemetry.service-name", "ALDAVRAH_TELEMETRY_SERVICE_NAME",
                        "aldavrah-impl"),
                resolver.value("aldavrah.telemetry.otlp-endpoint", "ALDAVRAH_OTEL_EXPORTER_OTLP_ENDPOINT",
                        "OTEL_EXPORTER_OTLP_ENDPOINT", "http://localhost:4318"),
                resolver.bool("aldavrah.telemetry.prometheus-enabled", "ALDAVRAH_PROMETHEUS_ENABLED", true),
                resolver.integer("aldavrah.telemetry.prometheus-port", "ALDAVRAH_PROMETHEUS_PORT", 9464),
                resolver.value("aldavrah.telemetry.prometheus-path", "ALDAVRAH_PROMETHEUS_PATH", "/metrics"),
                resolver.bool("aldavrah.telemetry.langchain4j-micrometer-enabled",
                        "ALDAVRAH_LANGCHAIN4J_MICROMETER_ENABLED", true));
        Resources resources = new Resources(
                resolver.value("aldavrah.resources.agents-location", "ALDAVRAH_AGENTS_LOCATION", "classpath:/agents/"),
                resolver.value("aldavrah.resources.rag-location", "ALDAVRAH_RAG_LOCATION", "classpath:/rag/"),
                resolver.value("aldavrah.resources.workflows-location", "ALDAVRAH_WORKFLOWS_LOCATION",
                        "classpath:/workflows/"));
        AgentDb agentDb = new AgentDb(
                resolver.value("aldavrah.agentdb.jdbc-url", "ALDAVRAH_AGENTDB_JDBC_URL",
                        "jdbc:postgresql://localhost:5433/agentdb"),
                resolver.value("aldavrah.agentdb.username", "ALDAVRAH_AGENTDB_USERNAME", "agentdb"),
                resolver.value("aldavrah.agentdb.password", "ALDAVRAH_AGENTDB_PASSWORD", "agentdb"));
        return new AldavrahProperties(persistence, jobrunr, llm, memory, rag, telemetry, resources, agentDb);
    }

    private static Map<String, String> flattenYaml(String yaml) {
        Map<String, String> values = new HashMap<>();
        ArrayDeque<String> path = new ArrayDeque<>();
        ArrayDeque<Integer> indents = new ArrayDeque<>();
        for (String rawLine : yaml.split("\\R")) {
            String withoutComment = rawLine.split("#", 2)[0];
            if (withoutComment.isBlank() || withoutComment.trim().startsWith("- ")) {
                continue;
            }
            int indent = withoutComment.length() - withoutComment.stripLeading().length();
            while (!indents.isEmpty() && indent <= indents.peekLast()) {
                indents.removeLast();
                path.removeLast();
            }
            String line = withoutComment.trim();
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = line.substring(0, colon).trim();
            String value = line.substring(colon + 1).trim();
            if (value.isEmpty()) {
                path.addLast(key);
                indents.addLast(indent);
                continue;
            }
            ArrayDeque<String> fullPath = new ArrayDeque<>(path);
            fullPath.addLast(key);
            values.put(String.join(".", fullPath), unquote(resolvePlaceholder(value, System.getenv())));
        }
        return values;
    }

    private static String resolvePlaceholder(String value, Map<String, String> env) {
        Matcher matcher = PLACEHOLDER.matcher(value);
        if (matcher.matches()) {
            return env.getOrDefault(matcher.group(1), matcher.group(2));
        }
        return value;
    }

    private static String unquote(String value) {
        if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    public record Persistence(String type, String jdbcUrl, String username, String password) {
        public static Persistence defaults() {
            return new Persistence("postgres", "jdbc:postgresql://localhost:5432/jobrunr", "jobrunr", "jobrunr");
        }
    }

    public record JobRunr(boolean enabled, int workers, boolean dashboardEnabled, int dashboardPort,
                          boolean micrometerEnabled, boolean virtualThreadsEnabled) {
        public static JobRunr defaults() {
            return new JobRunr(true, 4, false, 8000, true, true);
        }
    }

    public record Llm(String provider, String apiHost, String apiKey, String model, boolean logRequests,
                      boolean logResponses) {
        public Llm {
            provider = Objects.requireNonNullElse(provider, "openai-compatible");
            apiHost = Objects.requireNonNullElse(apiHost, "");
            apiKey = Objects.requireNonNullElse(apiKey, "");
            model = Objects.requireNonNullElse(model, "gpt-5-mini");
        }

        public static Llm defaults() {
            return new Llm("openai-compatible", "", "", "gpt-5-mini", false, false);
        }

        public void requireConfigured() {
            if (apiHost == null || apiHost.isBlank()) {
                throw new IllegalStateException("LLM_API_HOST or aldavrah.llm.api-host is required for agentic workflow execution");
            }
            if (apiKey == null || apiKey.isBlank()) {
                throw new IllegalStateException("LLM_API_KEY or aldavrah.llm.api-key is required for agentic workflow execution");
            }
            if (model == null || model.isBlank()) {
                throw new IllegalStateException("LLM_MODEL or aldavrah.llm.model is required for agentic workflow execution");
            }
        }
    }

    public record Memory(String type) {
        public static Memory defaults() {
            return new Memory("postgres");
        }
    }

    public record Rag(String provider, Qdrant qdrant) {
        public static Rag defaults() {
            return new Rag("qdrant", Qdrant.defaults());
        }
    }

    public record Qdrant(String url, int grpcPort, String collection, int vectorSize) {
        public static Qdrant defaults() {
            return new Qdrant("http://localhost:6333", 6334, "market_research", 4);
        }
    }

    public record Telemetry(
            boolean enabled,
            String serviceName,
            String otlpEndpoint,
            boolean prometheusEnabled,
            int prometheusPort,
            String prometheusPath,
            boolean langchain4jMicrometerEnabled) {
        public static Telemetry defaults() {
            return new Telemetry(true, "aldavrah-impl", "http://localhost:4318", true, 9464, "/metrics", true);
        }
    }

    public record Resources(String agentsLocation, String ragLocation, String workflowsLocation) {
        public static Resources defaults() {
            return new Resources("classpath:/agents/", "classpath:/rag/", "classpath:/workflows/");
        }
    }

    public record AgentDb(String jdbcUrl, String username, String password) {
        public static AgentDb defaults() {
            return new AgentDb("jdbc:postgresql://localhost:5433/agentdb", "agentdb", "agentdb");
        }
    }

    private static final class Resolver {
        private final Map<String, String> configured;
        private final Map<String, String> env;
        private final Properties system;

        private Resolver(Map<String, String> configured, Map<String, String> env, Properties system) {
            this.configured = Objects.requireNonNullElse(configured, Map.of());
            this.env = Objects.requireNonNullElse(env, Map.of());
            this.system = Objects.requireNonNullElseGet(system, Properties::new);
        }

        private String value(String key, String envName, String defaultValue) {
            return value(key, envName, null, defaultValue);
        }

        private String value(String key, String envName, String legacyEnvName, String defaultValue) {
            String systemValue = system.getProperty(key);
            if (systemValue != null && !systemValue.isBlank()) {
                return systemValue;
            }
            String configuredValue = configured.get(key);
            if (configuredValue != null && !configuredValue.isBlank()) {
                return configuredValue;
            }
            String envValue = env.get(envName);
            if (envValue != null && !envValue.isBlank()) {
                return envValue;
            }
            if (legacyEnvName != null) {
                String legacyEnvValue = env.get(legacyEnvName);
                if (legacyEnvValue != null && !legacyEnvValue.isBlank()) {
                    return legacyEnvValue;
                }
            }
            return defaultValue;
        }

        private boolean bool(String key, String envName, boolean defaultValue) {
            return Boolean.parseBoolean(value(key, envName, Boolean.toString(defaultValue)));
        }

        private int integer(String key, String envName, int defaultValue) {
            return Integer.parseInt(value(key, envName, Integer.toString(defaultValue)));
        }
    }
}
