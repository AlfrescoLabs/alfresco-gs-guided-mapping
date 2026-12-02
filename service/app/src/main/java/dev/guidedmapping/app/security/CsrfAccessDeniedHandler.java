package dev.guidedmapping.app.security;

import dev.guidedmapping.app.api.JsonErrors;
import dev.guidedmapping.connector.api.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/** Writes {@code 403 CSRF_INVALID}; the UI then calls GET /api/config for a fresh token and retries once. */
public class CsrfAccessDeniedHandler implements AccessDeniedHandler {

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException exception)
            throws IOException {
        JsonErrors.write(response, HttpServletResponse.SC_FORBIDDEN, ErrorCode.CSRF_INVALID);
    }
}
