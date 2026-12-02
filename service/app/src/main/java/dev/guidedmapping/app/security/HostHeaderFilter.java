package dev.guidedmapping.app.security;

import dev.guidedmapping.app.api.ApiError;
import dev.guidedmapping.app.api.JsonErrors;
import dev.guidedmapping.connector.api.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import org.springframework.web.filter.OncePerRequestFilter;

/** Rejects requests whose Host header is not in {@code ALLOWED_HOSTS} (port stripped, case-insensitive). */
public class HostHeaderFilter extends OncePerRequestFilter {

    private final List<String> allowedHosts;

    public HostHeaderFilter(List<String> allowedHosts) {
        this.allowedHosts =
                allowedHosts.stream().map(host -> host.toLowerCase(Locale.ROOT)).toList();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String host = hostName(request.getHeader("Host"));
        if (host == null || !allowedHosts.contains(host)) {
            JsonErrors.write(
                    response, ApiError.status(ErrorCode.HOST_NOT_ALLOWED).value(), ErrorCode.HOST_NOT_ALLOWED);
            return;
        }
        chain.doFilter(request, response);
    }

    /** The host part of a Host header: the text inside {@code [...]} for IPv6, else the text before the port. */
    static String hostName(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        String value = header.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("[")) {
            int end = value.indexOf(']');
            return end < 0 ? null : value.substring(1, end);
        }
        int colon = value.indexOf(':');
        return colon < 0 ? value : value.substring(0, colon);
    }
}
