package io.aldavrah.orchestrator.enquer;

import com.sun.net.httpserver.HttpServer;
import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.migration.AldavrahAgentDbMigration;
import io.aldavrah.orchestrator.observability.AldavrahTelemetry;
import io.aldavrah.orchestrator.persistence.AldavrahPostgresDataSourceFactory;

import javax.sql.DataSource;

public final class AldavrahEnquerApplication {
    private AldavrahEnquerApplication() {
    }

    public static HttpServer start(AldavrahProperties properties, int port) {
        DataSource dataSource = AldavrahPostgresDataSourceFactory.create(properties.persistence());
        AldavrahJobRunr jobRunr = AldavrahJobRunr.initializeScheduler(properties, dataSource);
        return start(properties, port, jobRunr);
    }

    public static HttpServer start(AldavrahProperties properties, int port, AldavrahJobRunr jobRunr) {
        AldavrahTelemetry telemetry = AldavrahTelemetry.create(properties);
        Runtime.getRuntime().addShutdownHook(new Thread(telemetry::close, "aldavrah-enquer-telemetry-shutdown"));
        DataSource agentDataSource = AldavrahPostgresDataSourceFactory.create(new AldavrahProperties.Persistence(
                "postgres",
                properties.agentDb().jdbcUrl(),
                properties.agentDb().username(),
                properties.agentDb().password()));
        AldavrahAgentDbMigration.migrate(agentDataSource);
        WorkflowMetadataRepository repository = new WorkflowMetadataRepository(agentDataSource);
        AgentRegistryRepository agentRegistryRepository = new AgentRegistryRepository(agentDataSource);
        return new WorkflowGraphQlService(repository, agentRegistryRepository, jobRunr, telemetry).start(port);
    }
}
