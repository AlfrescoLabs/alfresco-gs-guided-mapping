package dev.guidedmapping.app.api;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps errors to the JSON body {@code { code, textKey }}. Details go only to the server log. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiErrorException.class)
    ResponseEntity<Map<String, Object>> withExtras(ApiErrorException e) {
        LOG.warn("Request failed with {}: {}", e.code(), e.getMessage());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", e.code().name());
        body.put("textKey", ApiError.textKey(e.code()));
        body.putAll(e.extra());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(ApiError.status(e.code()));
        e.headers().forEach(builder::header);
        return builder.body(body);
    }

    @ExceptionHandler(RepositoryException.class)
    ResponseEntity<ApiError.Body> repository(RepositoryException e) {
        LOG.warn("Request failed with {}: {}", e.code(), e.getMessage());
        return ResponseEntity.status(ApiError.status(e.code())).body(ApiError.Body.of(e.code()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ApiError.Body> invalid(Exception e) {
        LOG.warn("Invalid request: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(ApiError.status(ErrorCode.INVALID_REQUEST))
                .body(ApiError.Body.of(ErrorCode.INVALID_REQUEST));
    }
}
