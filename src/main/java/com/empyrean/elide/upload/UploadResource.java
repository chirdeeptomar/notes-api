package com.empyrean.elide.upload;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;

/**
 * Accepts a file upload at {@code POST /api/v1/uploads} as {@code multipart/form-data}, under
 * the form field {@code file}.
 * <p>
 * Any content type is accepted. What happens to the bytes is decided by the {@link UploadHandler}
 * implementations on the classpath; a file no handler claims is accepted and described in the
 * response without being parsed. Supporting a format is a matter of adding a handler bean, not
 * editing this class. No handler ships with the endpoint, so by default every upload is
 * received, measured and reported as unhandled.
 * <p>
 * Nothing is persisted here. Reading, importing or storing the contents belongs to a handler.
 * <p>
 * Body size is bounded by Quarkus's own multipart limits
 * ({@code quarkus.http.limits.max-body-size}) rather than a check here.
 */
@Path("/api/v1/uploads")
public class UploadResource {

    private static final Logger LOG = Logger.getLogger(UploadResource.class);

    @Inject
    Instance<UploadHandler> handlers;

    /**
     * Handles one uploaded file.
     *
     * @param file the uploaded part, from the {@code file} form field
     * @return what was received and, for a handled type, what the handler found in it
     */
    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Upload a file of any type")
    @APIResponse(responseCode = "200", description = "Upload received; body reports what the handler found")
    @APIResponse(responseCode = "400", description = "No file part was supplied, or it could not be read")
    public UploadResult upload(@RestForm("file") FileUpload file) {
        if (file == null) {
            throw new BadRequestException("Missing required multipart form field: 'file'");
        }

        String fileName = file.fileName();
        String contentType = file.contentType();
        long size = sizeOf(file);

        UploadHandler handler = findHandler(contentType, fileName);
        if (handler == null) {
            LOG.debugf("No upload handler for contentType=%s fileName=%s; accepting without parsing",
                    contentType, fileName);
            return UploadResult.notHandled(fileName, contentType, size);
        }

        try (InputStream content = Files.newInputStream(file.uploadedFile())) {
            return handler.handle(fileName, contentType, size, content);
        } catch (IOException e) {
            throw new BadRequestException("Could not read uploaded file: " + e.getMessage(), e);
        }
    }

    /** First handler claiming the upload, or {@code null} when none does. */
    private UploadHandler findHandler(String contentType, String fileName) {
        for (UploadHandler handler : handlers) {
            if (handler.supports(contentType, fileName)) {
                return handler;
            }
        }
        return null;
    }

    /**
     * Size of the uploaded part. Read from the spooled file rather than trusting a client-sent
     * {@code Content-Length}, falling back to {@code 0} if it cannot be stat'ed.
     */
    private long sizeOf(FileUpload file) {
        try {
            return Files.size(file.uploadedFile());
        } catch (IOException e) {
            LOG.debugf(e, "Could not determine uploaded file size for %s", file.fileName());
            return 0L;
        }
    }
}
