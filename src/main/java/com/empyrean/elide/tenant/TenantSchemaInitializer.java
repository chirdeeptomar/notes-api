package com.empyrean.elide.tenant;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

/**
 * Creates each configured tenant's DB schema and {@code Note} table at application startup.
 * <p>
 * Only covers the key-protected tenants from {@link TenantInfo#getTenants()} — the default
 * tenant's schema is not provisioned here because it must already exist before Hibernate ORM's
 * own boot-time {@code drop-and-create} runs against it (which happens earlier than any
 * {@link StartupEvent} observer can run). The default tenant is therefore named after a schema
 * that already exists in a fresh database (see {@link TenantInfo#getDefaultTenant()}).
 * <p>
 * Observes {@link StartupEvent} at a low {@code @Priority} so it runs before other startup
 * observers (e.g. {@link MockNoteSeeder}) that depend on these schemas already existing.
 */
@ApplicationScoped
public class TenantSchemaInitializer {

    private static final Logger LOG = Logger.getLogger(TenantSchemaInitializer.class);

    @Inject
    DataSource dataSource;

    @Inject
    TenantInfo tenantInfo;

    void onStart(@Observes @Priority(1) StartupEvent ev) {
        for (String tenantId : tenantInfo.getTenants()) {
            provisionSchema(tenantId);
        }
    }

    private void provisionSchema(String tenantId) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA IF NOT EXISTS \"" + tenantId + "\"");
            statement.execute(createTableDdl(tenantId));
            LOG.infof("Provisioned tenant schema: %s", tenantId);
        } catch (Exception e) {
            throw new RuntimeException("Failed to provision tenant schema: " + tenantId, e);
        }
    }

    private String createTableDdl(String tenantId) {
        return """
                CREATE TABLE IF NOT EXISTS "%s".Note (
                    id uuid NOT NULL,
                    body varchar(255),
                    email varchar(255),
                    createdDate timestamp(6),
                    PRIMARY KEY (id)
                )
                """.formatted(tenantId);
    }
}
