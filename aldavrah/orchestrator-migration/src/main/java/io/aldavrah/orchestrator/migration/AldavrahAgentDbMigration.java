package io.aldavrah.orchestrator.migration;

import org.flywaydb.core.Flyway;

import javax.sql.DataSource;

public final class AldavrahAgentDbMigration {
    private static final String AGENTDB_LOCATION = "classpath:db/migration/agentdb";

    private AldavrahAgentDbMigration() {
    }

    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations(AGENTDB_LOCATION)
                .baselineOnMigrate(true)
                .load()
                .migrate();
    }
}
