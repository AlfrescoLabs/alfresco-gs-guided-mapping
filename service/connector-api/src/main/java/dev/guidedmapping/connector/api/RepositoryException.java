package dev.guidedmapping.connector.api;

/** A failure with a code of the REST API. The message holds details for the server log only. */
public class RepositoryException extends RuntimeException {

    private final ErrorCode code;

    public RepositoryException(ErrorCode code, String detail) {
        super(detail);
        this.code = code;
    }

    public RepositoryException(ErrorCode code, String detail, Throwable cause) {
        super(detail, cause);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
