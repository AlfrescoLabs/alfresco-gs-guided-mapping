package dev.guidedmapping.app.session;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Normalises the base URL that a user enters and builds the connection identity. The user enters
 * the server root; a trailing {@code /alfresco} and a trailing slash are removed.
 */
public final class IdentityNormaliser {

    private IdentityNormaliser() {}

    public static URI normaliseBaseUrl(String input) {
        URI uri;
        try {
            uri = new URI(input.trim());
        } catch (URISyntaxException e) {
            throw new RepositoryException(ErrorCode.INVALID_REQUEST, "Base URL is not a URL");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new RepositoryException(ErrorCode.INVALID_REQUEST, "Base URL must use http or https");
        }
        if (uri.getHost() == null
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null
                || uri.getRawUserInfo() != null) {
            throw new RepositoryException(
                    ErrorCode.INVALID_REQUEST, "Base URL must have a host and no query, fragment or user info");
        }
        int port = uri.getPort();
        if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
            port = -1;
        }
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.toLowerCase(Locale.ROOT).endsWith("/alfresco")) {
            path = path.substring(0, path.length() - "/alfresco".length());
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return URI.create(scheme + "://" + host + (port == -1 ? "" : ":" + port) + path);
    }

    public static String identity(String connector, URI normalisedBaseUrl, String username) {
        return connector + "|" + normalisedBaseUrl + "|" + username;
    }

    /** True for {@code localhost}, {@code 127.0.0.0/8} and {@code ::1}. */
    public static boolean isLoopbackHost(URI baseUrl) {
        String host = baseUrl.getHost();
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        return host.equals("localhost")
                || host.startsWith("127.")
                || host.equals("::1")
                || host.equals("0:0:0:0:0:0:0:1");
    }
}
