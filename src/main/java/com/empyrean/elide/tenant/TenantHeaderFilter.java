package com.empyrean.elide.tenant;

import io.vertx.ext.web.RoutingContext;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Resolves which tenant a JSON:API or GraphQL request belongs to from the {@code X-API-KEY}
 * header, and makes that tenant available to {@link RequestTenantResolver} via
 * {@link TenantContext#ROUTING_CONTEXT_KEY}.
 * <p>
 * A missing header resolves to {@link TenantInfo#getDefaultTenant()}; a header present but not
 * mapped to any tenant is rejected with {@code 401}. Only requests under the configured
 * JSON:API path ({@code elide.json-api.path}) or GraphQL path ({@code elide.graphql.path}) are
 * affected — other endpoints (docs, metrics) pass through untouched.
 * <p>
 * Runs {@link PreMatching}, i.e. on the Vert.x I/O thread before RESTEasy Reactive's own
 * request-scoped CDI context is active — see {@link TenantContext} for why the resolved
 * tenant is stored on the {@link RoutingContext} rather than a CDI-scoped bean.
 */
@Provider
@PreMatching
@Slf4j
public class TenantHeaderFilter implements ContainerRequestFilter {

    private static final String API_KEY_HEADER = "X-API-KEY";

    @Inject
    RoutingContext routingContext;

    @Inject
    TenantInfo tenantInfo;

    @ConfigProperty(name = "elide.json-api.path", defaultValue = "/api/v1")
    String jsonApiPath;

    @ConfigProperty(name = "elide.graphql.path", defaultValue = "/graphql/api/v1")
    String graphqlPath;

    /**
     * Resolves the tenant for {@code requestContext} and stores it on the request's
     * {@link RoutingContext}, or aborts the request with {@code 401} if an API key is present
     * but not recognized.
     *
     * @param requestContext the incoming request being filtered
     */
    @Override
    public void filter(ContainerRequestContext requestContext) {
        String path = requestContext.getUriInfo().getPath();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        boolean isGraphql = path.startsWith(graphqlPath);
        if (!path.startsWith(jsonApiPath) && !isGraphql) {
            return;
        }

        String apiKey = requestContext.getHeaderString(API_KEY_HEADER);
        String tenantId;
        if (apiKey == null || apiKey.isBlank()) {
            tenantId = tenantInfo.getDefaultTenant();
        } else {
            tenantId = tenantInfo.getTenantForKey(apiKey);
            if (tenantId == null) {
                reject(requestContext, "Unknown " + API_KEY_HEADER, isGraphql);
                return;
            }
        }

        routingContext.put(TenantContext.ROUTING_CONTEXT_KEY, tenantId);
        log.debug("filter resolved tenant={} for api key", tenantId);
    }

    private void reject(ContainerRequestContext requestContext, String detail, boolean isGraphql) {
        String body = isGraphql
                ? """
                        {"errors":[{"message":"%s"}]}
                        """.formatted(detail).strip()
                : """
                        {"errors":[{"status":"401","title":"Unauthorized","detail":"%s"}]}
                        """.formatted(detail).strip();
        MediaType mediaType = isGraphql ? MediaType.APPLICATION_JSON_TYPE : MediaType.valueOf("application/vnd.api+json");
        requestContext.abortWith(Response.status(Response.Status.UNAUTHORIZED)
                .type(mediaType)
                .entity(body)
                .build());
    }
}
