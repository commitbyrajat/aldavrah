package io.aldavrah.orchestrator.processor;

import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.jobrunr.AgentQueryProcessingJob;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.jobrunr.WorkflowProcessingJob;
import io.aldavrah.orchestrator.migration.AldavrahAgentDbMigration;
import io.aldavrah.orchestrator.memory.AldavrahPostgresChatMemoryStore;
import io.aldavrah.orchestrator.persistence.AldavrahPostgresDataSourceFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;

public final class AldavrahProcessorApplication {
    private static final Logger LOGGER = LoggerFactory.getLogger(AldavrahProcessorApplication.class);

    private AldavrahProcessorApplication() {
    }

    public static AldavrahJobRunr start(AldavrahProperties properties) {
        properties.llm().requireConfigured();
        LOGGER.info("Starting Aldavrah processor jobrunrEnabled={} workers={} virtualThreadsEnabled={} dashboardEnabled={} agentDb={}",
                properties.jobrunr().enabled(),
                properties.jobrunr().workers(),
                properties.jobrunr().virtualThreadsEnabled(),
                properties.jobrunr().dashboardEnabled(),
                properties.agentDb().jdbcUrl());
        DataSource jobRunrDataSource = AldavrahPostgresDataSourceFactory.create(properties.persistence());
        DataSource agentDataSource = AldavrahPostgresDataSourceFactory.create(new AldavrahProperties.Persistence(
                "postgres",
                properties.agentDb().jdbcUrl(),
                properties.agentDb().username(),
                properties.agentDb().password()));
        AldavrahAgentDbMigration.migrate(agentDataSource);
        WorkflowMetadataRepository repository = new WorkflowMetadataRepository(agentDataSource);
        WorkflowProcessor processor = new WorkflowProcessor(
                repository,
                properties,
                new AldavrahPostgresChatMemoryStore(agentDataSource));
        WorkflowProcessingJob.configure(processor::process);
        AgentQueryProcessor agentQueryProcessor = new AgentQueryProcessor(
                new AgentQueryRepository(agentDataSource),
                properties,
                new AldavrahPostgresChatMemoryStore(agentDataSource));
        AgentQueryProcessingJob.configure(agentQueryProcessor::process);
        AldavrahJobRunr jobRunr = AldavrahJobRunr.initialize(properties, jobRunrDataSource);
        processor.setJobRunr(jobRunr);
        LOGGER.info("Aldavrah processor started");
        return jobRunr;
    }
}
