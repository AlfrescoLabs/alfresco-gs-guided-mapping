package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.RepositoryException;

/** Maps repository HTTP statuses to error codes. Callers handle 400 and lookup 404 themselves. */
public final class StatusMapper {

    private StatusMapper() {}

    public static ErrorCode code(int status) {
        if (status == 401 || status == 403) {
            return ErrorCode.SIGN_IN_FAILED;
        }
        return ErrorCode.REPOSITORY_ERROR;
    }

    /** Throws for any non-2xx result. */
    public static HttpResult requireSuccess(HttpResult result, String what) {
        if (!result.isSuccess()) {
            throw new RepositoryException(code(result.status()), what + " returned " + result.status());
        }
        return result;
    }
}
