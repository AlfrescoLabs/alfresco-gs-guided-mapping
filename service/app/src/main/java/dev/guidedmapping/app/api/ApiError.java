package dev.guidedmapping.app.api;

import dev.guidedmapping.connector.api.ErrorCode;
import org.springframework.http.HttpStatus;

/** HTTP status and text key of each error code. */
public final class ApiError {

    private ApiError() {}

    public static HttpStatus status(ErrorCode code) {
        return switch (code) {
            case UNREACHABLE, SIGN_IN_FAILED, CERT_UNTRUSTED, REDIRECT_BLOCKED, REPOSITORY_ERROR ->
                HttpStatus.BAD_GATEWAY;
            case HOST_NOT_ALLOWED, INSECURE_HTTP_NOT_CONFIRMED, INVALID_REQUEST, INVALID_STATE ->
                HttpStatus.BAD_REQUEST;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case UNKNOWN_CONNECTION -> HttpStatus.NOT_FOUND;
            case SESSION_EXPIRED -> HttpStatus.UNAUTHORIZED;
            case SAMPLE_COOLDOWN -> HttpStatus.TOO_MANY_REQUESTS;
            case EXPORT_BLOCKED, NO_SCHEMA -> HttpStatus.CONFLICT;
            case CSRF_INVALID -> HttpStatus.FORBIDDEN;
        };
    }

    public static String textKey(ErrorCode code) {
        return switch (code) {
            case UNREACHABLE, REDIRECT_BLOCKED -> "error.unreachable";
            case SIGN_IN_FAILED -> "error.signInFailed";
            case CERT_UNTRUSTED -> "error.certUntrusted";
            case HOST_NOT_ALLOWED -> "error.hostNotAllowed";
            case TIMEOUT -> "error.timeout";
            case INSECURE_HTTP_NOT_CONFIRMED -> "error.insecureNotConfirmed";
            case INVALID_REQUEST -> "error.invalidRequest";
            case INVALID_STATE -> "error.invalidState";
            case UNKNOWN_CONNECTION -> "error.unknownConnection";
            case SESSION_EXPIRED -> "error.sessionExpired";
            case SAMPLE_COOLDOWN -> "error.sampleCooldown";
            case EXPORT_BLOCKED -> "error.exportBlocked";
            case NO_SCHEMA -> "error.noSchema";
            case CSRF_INVALID -> "error.csrf";
            case REPOSITORY_ERROR -> "error.repository";
        };
    }

    /** The JSON error body: {@code { code, textKey }}. */
    public record Body(String code, String textKey) {
        public static Body of(ErrorCode code) {
            return new Body(code.name(), ApiError.textKey(code));
        }
    }
}
