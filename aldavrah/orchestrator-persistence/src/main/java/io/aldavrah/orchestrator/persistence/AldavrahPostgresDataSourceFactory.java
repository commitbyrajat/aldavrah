package io.aldavrah.orchestrator.persistence;

import io.aldavrah.orchestrator.core.AldavrahProperties;
import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;

public final class AldavrahPostgresDataSourceFactory {
    private AldavrahPostgresDataSourceFactory() {
    }

    public static DataSource create(AldavrahProperties.Persistence persistence) {
        if (!"postgres".equalsIgnoreCase(persistence.type())) {
            throw new IllegalArgumentException("Aldavrah persistence type must be postgres");
        }
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setUrl(persistence.jdbcUrl());
        dataSource.setUser(persistence.username());
        dataSource.setPassword(persistence.password());
        return dataSource;
    }
}
