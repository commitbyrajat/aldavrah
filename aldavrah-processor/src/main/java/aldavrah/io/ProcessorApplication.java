package aldavrah.io;

import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.jobrunr.AldavrahJobRunr;
import io.aldavrah.orchestrator.processor.AldavrahProcessorApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CountDownLatch;

public final class ProcessorApplication {
    private static final Logger LOGGER = LoggerFactory.getLogger(ProcessorApplication.class);

    private ProcessorApplication() {
    }

    public static void main(String[] args) throws InterruptedException {
        AldavrahProperties properties = AldavrahProperties.fromClasspathApplicationYaml();
        AldavrahJobRunr jobRunr = AldavrahProcessorApplication.start(properties);
        Runtime.getRuntime().addShutdownHook(new Thread(jobRunr::close));
        LOGGER.info("aldavrah-processor JobRunr worker started");
        new CountDownLatch(1).await();
    }
}
