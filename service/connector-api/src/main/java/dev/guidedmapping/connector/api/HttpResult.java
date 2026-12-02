package dev.guidedmapping.connector.api;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/** The response of one repository request. */
public record HttpResult(int status, byte[] body, Map<String, String> headers) {

    public HttpResult {
        body = body == null ? new byte[0] : body;
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    public boolean isSuccess() {
        return status >= 200 && status < 300;
    }

    public String bodyText() {
        return new String(body, StandardCharsets.UTF_8);
    }
}
