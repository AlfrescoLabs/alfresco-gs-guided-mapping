package dev.guidedmapping.app.api;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import java.util.Map;

/** An API error with extra body fields and headers, for {@code SAMPLE_COOLDOWN} and {@code EXPORT_BLOCKED}. */
public class ApiErrorException extends RepositoryException {

    private final Map<String, Object> extra;
    private final Map<String, String> headers;

    public ApiErrorException(ErrorCode code, String detail, Map<String, Object> extra, Map<String, String> headers) {
        super(code, detail);
        this.extra = Map.copyOf(extra);
        this.headers = Map.copyOf(headers);
    }

    public Map<String, Object> extra() {
        return extra;
    }

    public Map<String, String> headers() {
        return headers;
    }
}
