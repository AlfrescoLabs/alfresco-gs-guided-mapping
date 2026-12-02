package dev.guidedmapping.app.api;

import dev.guidedmapping.connector.api.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Writes the JSON error body from servlet filters, where Spring MVC handlers do not run. */
public final class JsonErrors {

    private JsonErrors() {}

    public static void write(HttpServletResponse response, int status, ErrorCode code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"code\":\"" + code.name() + "\",\"textKey\":\"" + ApiError.textKey(code) + "\"}");
    }
}
