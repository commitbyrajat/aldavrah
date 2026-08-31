package io.aldavrah.orchestrator.enquer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AgentRegistryRepository {
    private static final ObjectMapper JSON = new ObjectMapper();

    private final DataSource dataSource;

    public AgentRegistryRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public AgentPublication save(String yaml, String sourcePath, AgentYamlDocument document) {
        String documentJson = toJson(document.root());
        String checksum = sha256(yaml);
        UUID generatedId = UUID.randomUUID();
        try (Connection connection = dataSource.getConnection()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                UUID agentId = upsertDocument(connection, generatedId, yaml, sourcePath, document, documentJson, checksum);
                replaceResources(connection, agentId, document.spec());
                connection.commit();
                connection.setAutoCommit(autoCommit);
                return new AgentPublication(agentId.toString(), document.name(), document.version(), document.pattern(), "ACTIVE");
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save agent YAML " + document.name(), e);
        }
    }

    public List<AgentWorkflowSummary> listActive() {
        String sql = """
                select id, name, version, pattern, status
                from agent_documents
                where status = 'ACTIVE'
                order by name, version
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            List<AgentWorkflowSummary> workflows = new ArrayList<>();
            while (resultSet.next()) {
                workflows.add(new AgentWorkflowSummary(
                        resultSet.getString("id"),
                        resultSet.getString("name"),
                        resultSet.getInt("version"),
                        resultSet.getString("pattern"),
                        resultSet.getString("status")));
            }
            return workflows;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to list active agentic workflows", e);
        }
    }

    public AgentQueryThread createThread(String agentId, String query, Map<String, String> traceContext) {
        ensureActiveAgent(agentId);
        String threadId = UUID.randomUUID().toString();
        String sql = """
                insert into agent_threads (id, agent_id, query, status, traceparent, tracestate)
                values (?::uuid, ?::uuid, ?, 'QUEUED', ?, ?)
                returning id, agent_id, query, status, job_id, error, traceparent, tracestate
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            statement.setString(2, agentId);
            statement.setString(3, query);
            statement.setString(4, traceContext.get("traceparent"));
            statement.setString(5, traceContext.get("tracestate"));
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return threadFrom(resultSet, null);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to create agent query thread for agent " + agentId, e);
        }
    }

    public AgentQueryThread markThreadScheduled(String threadId, String jobId) {
        String sql = """
                update agent_threads
                set status = 'SCHEDULED',
                    job_id = ?,
                    updated_at = now()
                where id = ?::uuid
                returning id, agent_id, query, status, job_id, error, traceparent, tracestate
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, jobId);
            statement.setString(2, threadId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalArgumentException("Unknown agent query thread " + threadId);
                }
                return threadFrom(resultSet, null);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to mark agent query thread scheduled " + threadId, e);
        }
    }

    public AgentQueryThread findThread(String threadId) {
        String sql = """
                select t.id, t.agent_id, t.query, t.status, t.job_id, t.error, t.traceparent, t.tracestate, r.response_text
                from agent_threads t
                left join thread_responses r on r.thread_id = t.id
                where t.id = ?::uuid
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return null;
                }
                return threadFrom(resultSet, resultSet.getString("response_text"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load agent query thread " + threadId, e);
        }
    }

    private void ensureActiveAgent(String agentId) {
        String sql = "select 1 from agent_documents where id = ?::uuid and status = 'ACTIVE'";
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, agentId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalArgumentException("Active agentic workflow not found for agentId " + agentId);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to verify active agentic workflow " + agentId, e);
        }
    }

    private static AgentQueryThread threadFrom(ResultSet resultSet, String response) throws SQLException {
        return new AgentQueryThread(
                resultSet.getString("id"),
                resultSet.getString("agent_id"),
                resultSet.getString("query"),
                resultSet.getString("status"),
                resultSet.getString("job_id"),
                response,
                resultSet.getString("error"),
                resultSet.getString("traceparent"),
                resultSet.getString("tracestate"));
    }

    private static UUID upsertDocument(
            Connection connection,
            UUID generatedId,
            String yaml,
            String sourcePath,
            AgentYamlDocument document,
            String documentJson,
            String checksum) throws SQLException {
        String sql = """
                insert into agent_documents
                  (id, api_version, kind, name, version, description, pattern, yaml_sha256, source_path, raw_yaml, document_json, status)
                values (?::uuid, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, 'ACTIVE')
                on conflict (name, version) do update
                set api_version = excluded.api_version,
                    kind = excluded.kind,
                    description = excluded.description,
                    pattern = excluded.pattern,
                    yaml_sha256 = excluded.yaml_sha256,
                    source_path = excluded.source_path,
                    raw_yaml = excluded.raw_yaml,
                    document_json = excluded.document_json,
                    status = 'ACTIVE',
                    updated_at = now()
                returning id
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, generatedId.toString());
            statement.setString(2, document.apiVersion());
            statement.setString(3, document.kind());
            statement.setString(4, document.name());
            statement.setInt(5, document.version());
            statement.setString(6, document.description());
            statement.setString(7, document.pattern());
            statement.setString(8, checksum);
            statement.setString(9, sourcePath);
            statement.setString(10, yaml);
            statement.setString(11, documentJson);
            try (var resultSet = statement.executeQuery()) {
                resultSet.next();
                return UUID.fromString(resultSet.getString("id"));
            }
        }
    }

    private static void replaceResources(Connection connection, UUID agentId, Map<String, Object> spec) throws SQLException {
        try (var statement = connection.prepareStatement("delete from agent_document_resources where agent_id = ?::uuid")) {
            statement.setString(1, agentId.toString());
            statement.executeUpdate();
        }
        try (var statement = connection.prepareStatement("delete from agent_document_dependencies where agent_id = ?::uuid")) {
            statement.setString(1, agentId.toString());
            statement.executeUpdate();
        }
        insertMapResources(connection, agentId, "agent", spec.get("agents"));
        insertMapResources(connection, agentId, "rag", spec.get("rag"));
        insertNodeResources(connection, agentId, spec.get("nodes"));
    }

    private static void insertMapResources(Connection connection, UUID agentId, String type, Object value) throws SQLException {
        if (!(value instanceof Map<?, ?> resources)) {
            return;
        }
        for (Map.Entry<?, ?> entry : resources.entrySet()) {
            String key = String.valueOf(entry.getKey());
            Object definition = entry.getValue();
            String ref = definition instanceof Map<?, ?> map && map.get("ref") instanceof String string ? string : null;
            insertResource(connection, agentId, type, key, ref, definition);
            insertDependency(connection, agentId, type, key, ref);
        }
    }

    private static void insertNodeResources(Connection connection, UUID agentId, Object value) throws SQLException {
        if (!(value instanceof List<?> nodes)) {
            return;
        }
        for (Object node : nodes) {
            if (!(node instanceof Map<?, ?> map)) {
                continue;
            }
            String key = map.get("id") == null ? UUID.randomUUID().toString() : String.valueOf(map.get("id"));
            String ref = map.get("ref") instanceof String string ? string : null;
            insertResource(connection, agentId, "node", key, ref, node);
            insertDependency(connection, agentId, "node", key, ref);
        }
    }

    private static void insertResource(
            Connection connection,
            UUID agentId,
            String type,
            String key,
            String ref,
            Object definition) throws SQLException {
        String sql = """
                insert into agent_document_resources
                  (id, agent_id, resource_type, resource_key, resource_ref, definition_json)
                values (?::uuid, ?::uuid, ?, ?, ?, ?::jsonb)
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, agentId.toString());
            statement.setString(3, type);
            statement.setString(4, key);
            statement.setString(5, ref);
            statement.setString(6, toJson(definition));
            statement.executeUpdate();
        }
    }

    private static void insertDependency(Connection connection, UUID agentId, String type, String key, String ref) throws SQLException {
        if (ref == null || ref.isBlank()) {
            return;
        }
        String sql = """
                insert into agent_document_dependencies
                  (id, agent_id, dependency_type, dependency_key, dependency_ref)
                values (?::uuid, ?::uuid, ?, ?, ?)
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, agentId.toString());
            statement.setString(3, type);
            statement.setString(4, key);
            statement.setString(5, ref);
            statement.executeUpdate();
        }
    }

    private static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unable to serialize YAML document as JSON", e);
        }
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
