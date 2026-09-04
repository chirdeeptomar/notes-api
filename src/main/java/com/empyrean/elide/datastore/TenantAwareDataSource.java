package com.empyrean.elide.datastore;

import com.empyrean.elide.tenant.TenantContext;
import com.empyrean.elide.tenant.TenantInfo;
import io.quarkus.arc.Arc;
import io.vertx.ext.web.RoutingContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.logging.Logger;

/**
 * Wraps the application's default {@link DataSource} so every JDBC connection handed to Elide's
 * {@code SQLQueryEngine} is scoped to the current request's tenant schema, the same way Hibernate
 * ORM's schema-per-tenant multi-tenancy is scoped by
 * {@link com.empyrean.elide.tenant.RequestTenantResolver}.
 * <p>
 * The aggregation store talks to the database over plain JDBC, not Hibernate, so it has no way to
 * participate in {@code RequestTenantResolver} on its own — this class is what makes analytic
 * queries (e.g. {@code noteStats}) honor the {@code X-API-KEY} tenant instead of always reading
 * one fixed schema.
 */
@RequiredArgsConstructor
@Slf4j
public class TenantAwareDataSource implements DataSource {

    private final DataSource delegate;
    private final TenantInfo tenantInfo;

    @Override
    public Connection getConnection() throws SQLException {
        return withTenantSchema(delegate.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return withTenantSchema(delegate.getConnection(username, password));
    }

    private Connection withTenantSchema(Connection connection) throws SQLException {
        connection.setSchema(resolveTenantId());
        return connection;
    }

    private String resolveTenantId() {
        RoutingContext routingContext = Arc.container().instance(RoutingContext.class).get();
        String tenantId = routingContext != null
                ? routingContext.get(TenantContext.ROUTING_CONTEXT_KEY)
                : null;
        String resolved = tenantId != null ? tenantId : tenantInfo.getDefaultTenant();
        log.debug("resolveTenantId(): routingContext tenantId={} -> resolved={}", tenantId, resolved);
        return resolved;
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return delegate.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        delegate.setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        delegate.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return delegate.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return delegate.getParentLogger();
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        return delegate.unwrap(iface);
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return delegate.isWrapperFor(iface);
    }
}
