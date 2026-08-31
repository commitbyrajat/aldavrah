package io.aldavrah.orchestrator.enquer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

public final class WorkflowMetadataRepository {
    private final DataSource dataSource;

    public WorkflowMetadataRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public WorkflowMetadata insert(
            String id,
            String workflowName,
            String workflowPath,
            String workflowYaml,
            String ragPath,
            String ragYaml,
            String agentPath,
            String agentYaml,
            Map<String, String> traceContext) {
        String sql = """
                insert into aldavrah_workflow_requests
                  (id, workflow_name, workflow_path, workflow_yaml, rag_path, rag_yaml, agent_path, agent_yaml, status, traceparent, tracestate)
                values (?::uuid, ?, ?, ?, ?, ?, ?, ?, 'ENQUEUED', ?, ?)
                returning *
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            statement.setString(2, workflowName);
            statement.setString(3, workflowPath);
            statement.setString(4, workflowYaml);
            statement.setString(5, ragPath);
            statement.setString(6, ragYaml);
            statement.setString(7, agentPath);
            statement.setString(8, agentYaml);
            statement.setString(9, traceContext.get("traceparent"));
            statement.setString(10, traceContext.get("tracestate"));
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return from(resultSet);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to persist Aldavrah workflow request " + id, e);
        }
    }

    public void markScheduled(String id, String jobId) {
        String sql = """
                update aldavrah_workflow_requests
                set job_id = ?, status = 'SCHEDULED', updated_at = now()
                where id = ?::uuid
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, jobId);
            statement.setString(2, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to mark Aldavrah workflow request scheduled " + id, e);
        }
    }

    public Optional<WorkflowMetadata> find(String id) {
        String sql = "select * from aldavrah_workflow_requests where id = ?::uuid";
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(from(resultSet));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load Aldavrah workflow request " + id, e);
        }
    }

    private static WorkflowMetadata from(ResultSet resultSet) throws SQLException {
        return new WorkflowMetadata(
                resultSet.getString("id"),
                resultSet.getString("workflow_name"),
                resultSet.getString("workflow_path"),
                resultSet.getString("workflow_yaml"),
                resultSet.getString("rag_path"),
                resultSet.getString("rag_yaml"),
                resultSet.getString("agent_path"),
                resultSet.getString("agent_yaml"),
                resultSet.getString("status"),
                resultSet.getString("job_id"),
                resultSet.getString("result_json"),
                resultSet.getString("error"),
                resultSet.getString("traceparent"),
                resultSet.getString("tracestate"),
                resultSet.getObject("created_at", OffsetDateTime.class),
                resultSet.getObject("updated_at", OffsetDateTime.class));
    }
}
