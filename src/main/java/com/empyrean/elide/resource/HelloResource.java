package com.empyrean.elide.resource;

import com.empyrean.elide.ElideSetting;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * A plain JAX-RS resource served under the same {@code /api/v1} base path as
 * Elide's generated
 * endpoints, showing that hand-written REST resources can coexist with Elide on
 * the same
 * Quarkus app. Registered in the Swagger/OpenAPI doc by
 * {@link ElideSetting#buildSwagger()}.
 */
@Path("/api/v1/hello")
public class HelloResource {

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String hello() {
        return "Hello From Notes API";
    }
}
