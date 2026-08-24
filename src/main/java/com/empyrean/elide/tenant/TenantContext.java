package com.empyrean.elide.tenant;

/**
 * Holds the key under which the resolved tenant name is stored on a request's
 * {@link io.vertx.ext.web.RoutingContext}.
 * <p>
 * A {@code RoutingContext} attribute is used, rather than a CDI {@code @RequestScoped} bean,
 * because {@link TenantHeaderFilter} (which sets the value) runs on the Vert.x I/O thread
 * before RESTEasy Reactive activates its own request-scoped CDI context — a scoped bean
 * written there would not be visible to {@link RequestTenantResolver}, which reads the value
 * later from Hibernate's tenant-resolution callback.
 */
public final class TenantContext {

    /** The {@code RoutingContext} attribute key under which the resolved tenant name is stored. */
    public static final String ROUTING_CONTEXT_KEY = "notes.tenantId";

    private TenantContext() {
    }
}
