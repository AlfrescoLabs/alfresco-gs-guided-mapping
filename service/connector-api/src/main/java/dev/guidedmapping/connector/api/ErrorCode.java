package dev.guidedmapping.connector.api;

/** Error codes of the REST API. The HTTP status and text key of each code are fixed in the API layer. */
public enum ErrorCode {
    UNREACHABLE,
    SIGN_IN_FAILED,
    CERT_UNTRUSTED,
    HOST_NOT_ALLOWED,
    TIMEOUT,
    REDIRECT_BLOCKED,
    INSECURE_HTTP_NOT_CONFIRMED,
    INVALID_REQUEST,
    INVALID_STATE,
    UNKNOWN_CONNECTION,
    SESSION_EXPIRED,
    SAMPLE_COOLDOWN,
    EXPORT_BLOCKED,
    NO_SCHEMA,
    CSRF_INVALID,
    REPOSITORY_ERROR
}
