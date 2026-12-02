package dev.guidedmapping.app.api;

import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.SchemaItem;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Locale;
import java.util.Optional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Looks up one value directly in the repository, for values beyond the schema caps. */
@RestController
public class LookupController {

    @PostMapping("/api/connections/{id}/lookup")
    public Dtos.LookupResponse lookup(
            @PathVariable String id, @Valid @RequestBody Dtos.LookupRequest body, HttpServletRequest request) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(id);
        state.schema();
        LookupKind kind;
        try {
            kind = LookupKind.valueOf(body.kind().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new RepositoryException(ErrorCode.INVALID_REQUEST, "Unknown lookup kind " + body.kind());
        }
        String key = kind + "|" + body.value();
        SchemaItem cached = state.lookupCache().get(key);
        Optional<SchemaItem> found =
                cached != null ? Optional.of(cached) : state.connector().lookup(state.settings(), kind, body.value());
        found.ifPresent(item -> state.lookupCache().put(key, item));
        return new Dtos.LookupResponse(found.isPresent(), found.orElse(null), found.isPresent());
    }
}
