package io.aldavrah.orchestrator.jobrunr;

import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.observability.AldavrahMicrometer;
import org.jobrunr.configuration.JobRunrMicroMeterIntegration;
import org.jobrunr.configuration.JobRunr;
import org.jobrunr.configuration.JobRunrConfiguration;
import org.jobrunr.scheduling.JobScheduler;
import org.jobrunr.jobs.JobId;
import org.jobrunr.server.BackgroundJobServerConfiguration;
import org.jobrunr.server.configuration.BackgroundJobServerThreadType;
import org.jobrunr.server.configuration.DefaultBackgroundJobServerWorkerPolicy;
import org.jobrunr.storage.StorageProvider;
import org.jobrunr.storage.sql.common.SqlStorageProviderFactory;

import javax.sql.DataSource;
import java.util.Objects;

public final class AldavrahJobRunr implements AutoCloseable {
    private final StorageProvider storageProvider;
    private final JobRunrConfiguration.JobRunrConfigurationResult configuration;

    private AldavrahJobRunr(StorageProvider storageProvider, JobRunrConfiguration.JobRunrConfigurationResult configuration) {
        this.storageProvider = storageProvider;
        this.configuration = configuration;
    }

    public static AldavrahJobRunr initialize(AldavrahProperties properties, DataSource dataSource) {
        return initialize(properties, dataSource, properties.jobrunr().enabled());
    }

    public static AldavrahJobRunr initializeScheduler(AldavrahProperties properties, DataSource dataSource) {
        return initialize(properties, dataSource, false);
    }

    private static AldavrahJobRunr initialize(
            AldavrahProperties properties,
            DataSource dataSource,
            boolean backgroundJobServerEnabled) {
        Objects.requireNonNull(properties, "properties");
        Objects.requireNonNull(dataSource, "dataSource");
        JobRunr.destroy();
        StorageProvider storageProvider = SqlStorageProviderFactory.using(dataSource);
        JobRunrConfiguration configuration = JobRunr.configure().useStorageProvider(storageProvider);
        if (properties.jobrunr().micrometerEnabled() && properties.telemetry().prometheusEnabled()) {
            configuration.useMetrics(new JobRunrMicroMeterIntegration(AldavrahMicrometer.registry(properties)));
        }
        if (backgroundJobServerEnabled) {
            configuration.useBackgroundJobServer(backgroundJobServerConfiguration(properties.jobrunr()));
        }
        if (properties.jobrunr().dashboardEnabled()) {
            configuration.useDashboard(properties.jobrunr().dashboardPort());
        }
        return new AldavrahJobRunr(storageProvider, configuration.initialize());
    }

    private static BackgroundJobServerConfiguration backgroundJobServerConfiguration(AldavrahProperties.JobRunr properties) {
        BackgroundJobServerThreadType threadType = properties.virtualThreadsEnabled()
                ? BackgroundJobServerThreadType.VirtualThreads
                : BackgroundJobServerThreadType.PlatformThreads;
        DefaultBackgroundJobServerWorkerPolicy workerPolicy = properties.workers() > 0
                ? new DefaultBackgroundJobServerWorkerPolicy(properties.workers(), threadType)
                : new DefaultBackgroundJobServerWorkerPolicy(threadType);
        return BackgroundJobServerConfiguration
                .usingStandardBackgroundJobServerConfiguration()
                .andBackgroundJobServerWorkerPolicy(workerPolicy);
    }

    public String enqueueWorkflowCheckpoint(String workflowName) {
        JobId jobId = configuration.getJobScheduler().enqueue(
                () -> AldavrahJobRunrCheckpointJobs.checkpoint(workflowName));
        return jobId.toString();
    }

    public JobScheduler jobScheduler() {
        return configuration.getJobScheduler();
    }

    public long totalJobs() {
        return storageProvider.getJobStats().getTotal();
    }

    @Override
    public void close() {
        if (configuration.getBackgroundJobServer() != null) {
            configuration.getBackgroundJobServer().stop();
        }
        if (configuration.getDashboardWebServer() != null) {
            configuration.getDashboardWebServer().stop();
        }
        storageProvider.close();
        JobRunr.destroy();
    }
}
