package io.aldavrah.orchestrator.processor;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;

public final class WorkflowMetadataRepository {
    private final DataSource dataSource;

    public WorkflowMetadataRepository(DataSource dataSource) {
        this.dataSource = dataSource;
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

    public void markRunning(String id) {
        updateStatus(id, "RUNNING", null, null);
    }

    public void markCompleted(String id, String resultJson) {
        updateStatus(id, "COMPLETED", resultJson, null);
    }

    public void markFailed(String id, String error) {
        updateStatus(id, "FAILED", null, error);
    }

    private void updateStatus(String id, String status, String resultJson, String error) {
        String sql = """
                update aldavrah_workflow_requests
                set status = ?,
                    result_json = coalesce(?::jsonb, result_json),
                    error = ?,
                    updated_at = now()
                where id = ?::uuid
                """;
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql)) {
            statement.setString(1, status);
            statement.setString(2, resultJson);
            statement.setString(3, error);
            statement.setString(4, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to update Aldavrah workflow request " + id, e);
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
