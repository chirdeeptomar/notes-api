package com.empyrean.elide.resource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * A plain JAX-RS resource served under the same {@code /api/v1} base path as
 * Elide's generated
 * endpoints, showing that hand-written REST resources can coexist with Elide on
 * the same
 * Quarkus app. It needs no OpenAPI wiring: Quarkus scans {@code @Path} classes at
 * build time and
 * {@link com.empyrean.elide.openapi.ScannedResourcePaths} merges the scan into
 * the {@code /api-docs} document.
 */
@Path("/api/v1/hello")
public class HelloResource {

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String hello() {
        return "Hello From Notes API";
    }
}
