package dev.guidedmapping.connector.api;

import java.time.Duration;

/**
 * Transport to one repository. The implementation applies the address check, the request limit,
 * retries and authentication; connectors only build requests and read responses.
 */
public interface RepositoryHttp {

    HttpResult send(HttpRequestSpec request, Duration timeout);
}
