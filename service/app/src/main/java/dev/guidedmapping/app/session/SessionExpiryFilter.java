package dev.guidedmapping.app.session;

import dev.guidedmapping.app.api.ApiError;
import dev.guidedmapping.app.api.JsonErrors;
import dev.guidedmapping.connector.api.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Answers {@code 401 SESSION_EXPIRED} when a request names a session that no longer exists.
 * {@code GET /api/config} and {@code POST /api/connections} pass, so the UI can start a new session
 * and sign in again.
 */
public class SessionExpiryFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/")) {
            return true;
        }
        boolean config = path.equals("/api/config") && request.getMethod().equals("GET");
        boolean connect = path.equals("/api/connections") && request.getMethod().equals("POST");
        return config || connect;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid()) {
            JsonErrors.write(
                    response, ApiError.status(ErrorCode.SESSION_EXPIRED).value(), ErrorCode.SESSION_EXPIRED);
            return;
        }
        chain.doFilter(request, response);
    }
}
