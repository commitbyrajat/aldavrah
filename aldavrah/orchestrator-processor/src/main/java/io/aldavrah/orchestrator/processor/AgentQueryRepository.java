package io.aldavrah.orchestrator.processor;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

public final class AgentQueryRepository {
    private static final ObjectMapper JSON = new ObjectMapper();

    private final DataSource dataSource;

    public AgentQueryRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public AgentQueryThread markRunningAndLoad(String threadId) {
        String sql = """
                update agent_threads t
                set status = 'RUNNING',
                    updated_at = now()
                from agent_documents d
                where t.agent_id = d.id
                  and t.id = ?::uuid
                  and d.status = 'ACTIVE'
                returning t.id,
                          t.agent_id,
                          t.query,
                          d.name,
                          d.version,
                          d.pattern,
                          d.raw_yaml,
                          t.traceparent,
                          t.tracestate
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalArgumentException("Active agent query thread not found " + threadId);
                }
                return new AgentQueryThread(
                        resultSet.getString("id"),
                        resultSet.getString("agent_id"),
                        resultSet.getString("name"),
                        resultSet.getInt("version"),
                        resultSet.getString("pattern"),
                        resultSet.getString("raw_yaml"),
                        resultSet.getString("query"),
                        resultSet.getString("traceparent"),
                        resultSet.getString("tracestate"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load agent query thread " + threadId, e);
        }
    }

    public void markCompleted(String threadId, String response) {
        String responseJson = toJson(Map.of("response", response));
        try (Connection connection = dataSource.getConnection()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                upsertResponse(connection, threadId, response, responseJson);
                updateStatus(connection, threadId, "COMPLETED", null);
                connection.commit();
                connection.setAutoCommit(autoCommit);
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to complete agent query thread " + threadId, e);
        }
    }

    public void markFailed(String threadId, String error) {
        try (Connection connection = dataSource.getConnection()) {
            updateStatus(connection, threadId, "FAILED", error);
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to fail agent query thread " + threadId, e);
        }
    }

    private static void upsertResponse(Connection connection, String threadId, String response, String responseJson) throws SQLException {
        String sql = """
                insert into thread_responses (id, thread_id, response_text, response_json)
                values (?::uuid, ?::uuid, ?, ?::jsonb)
                on conflict (thread_id) do update
                set response_text = excluded.response_text,
                    response_json = excluded.response_json,
                    created_at = now()
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, threadId);
            statement.setString(3, response);
            statement.setString(4, responseJson);
            statement.executeUpdate();
        }
    }

    private static void updateStatus(Connection connection, String threadId, String status, String error) throws SQLException {
        String sql = """
                update agent_threads
                set status = ?,
                    error = ?,
                    updated_at = now()
                where id = ?::uuid
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, status);
            statement.setString(2, error);
            statement.setString(3, threadId);
            statement.executeUpdate();
        }
    }

    private static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to serialize agent query response", e);
        }
    }
}
