package com.empyrean.elide.tenant;

import io.quarkus.arc.Arc;
import io.quarkus.hibernate.orm.PersistenceUnitExtension;
import io.quarkus.hibernate.orm.runtime.tenant.TenantResolver;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import lombok.extern.slf4j.Slf4j;

/**
 * Tells Hibernate ORM's schema-per-tenant multi-tenancy which schema to use for the current
 * unit of work, based on the tenant resolved earlier by {@link TenantHeaderFilter}.
 * <p>
 * Must carry {@link PersistenceUnitExtension} to be picked up by Hibernate ORM as the active
 * {@link TenantResolver} for this persistence unit.
 */
@ApplicationScoped
@PersistenceUnitExtension
@Slf4j
public class RequestTenantResolver implements TenantResolver {

    @Inject
    TenantInfo tenantInfo;

    /**
     * @return the tenant used when no request is in progress (e.g. during Hibernate ORM's own
     * boot-time schema generation), which is {@link TenantInfo#getDefaultTenant()}
     */
    @Override
    public String getDefaultTenantId() {
        return tenantInfo.getDefaultTenant();
    }

    /**
     * @return the tenant resolved for the in-flight request from the {@link RoutingContext}
     * (see {@link TenantContext#ROUTING_CONTEXT_KEY}), or the default tenant if none was set
     */
    @Override
    public String resolveTenantId() {
        RoutingContext routingContext = Arc.container().instance(RoutingContext.class).get();
        String tenantId = routingContext != null
                ? routingContext.get(TenantContext.ROUTING_CONTEXT_KEY)
                : null;
        String resolved = tenantId != null ? tenantId : getDefaultTenantId();
        log.debug("resolveTenantId(): routingContext tenantId={} -> resolved={}", tenantId, resolved);
        return resolved;
    }
}
