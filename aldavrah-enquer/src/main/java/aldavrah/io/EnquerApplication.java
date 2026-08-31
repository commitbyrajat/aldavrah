package aldavrah.io;

import io.aldavrah.orchestrator.core.AldavrahProperties;
import io.aldavrah.orchestrator.enquer.AldavrahEnquerApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class EnquerApplication {
    private static final Logger LOGGER = LoggerFactory.getLogger(EnquerApplication.class);

    private EnquerApplication() {
    }

    public static void main(String[] args) {
        AldavrahProperties properties = AldavrahProperties.fromClasspathApplicationYaml();
        int port = Integer.parseInt(System.getProperty(
                "ALDAVRAH_ENQUER_PORT",
                System.getenv().getOrDefault("ALDAVRAH_ENQUER_PORT", "8081")));
        AldavrahEnquerApplication.start(properties, port);
        LOGGER.info("aldavrah-enquer GraphQL endpoint listening on http://localhost:{}/graphql", port);
    }
}
