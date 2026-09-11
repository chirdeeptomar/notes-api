package com.empyrean.elide.openapi;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;

/**
 * A JAX-RS resource that exists only for {@link ApiDocsScanTest}. It is
 * deliberately not referenced by any OpenAPI wiring, so that finding it in
 * {@code /api-docs} proves resources are picked up by scanning alone.
 */
@Path("/api/v1/scanned-probe")
public class ScannedTestResource {

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    @Operation(summary = "Probe endpoint")
    public String probe() {
        return "probe";
    }
}
