package dev.guidedmapping.app.api;

import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.check.SourceConverter;
import dev.guidedmapping.core.model.Source;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reads the schema of a connection. The previous schema's sources become earlier sources (for F4). */
@RestController
public class SchemaController {

    @PostMapping("/api/connections/{id}/schema")
    public Dtos.SchemaResponse read(@PathVariable String id, HttpServletRequest request) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(id);
        RepositorySchema schema = state.connector().readSchema(state.settings());
        state.replaceSchema(schema, sourceKeys(state.currentSchema()));
        Dtos.Counts counts = new Dtos.Counts(
                schema.locations().size(),
                schema.types().size(),
                schema.properties().size(),
                schema.tags().size() + schema.categories().size());
        return new Dtos.SchemaResponse(schema, counts, schema.caps());
    }

    static Set<String> sourceKeys(RepositorySchema schema) {
        Set<String> keys = new LinkedHashSet<>();
        if (schema == null) {
            return keys;
        }
        schema.locations().forEach(item -> keys.add(SourceConverter.key(new Source.LocationSource(item.path(), true))));
        schema.types().forEach(item -> keys.add(SourceConverter.key(new Source.TypeSource(item.qname()))));
        schema.tags().forEach(item -> keys.add(SourceConverter.key(new Source.TagSource(item.name()))));
        schema.categories().forEach(item -> keys.add(SourceConverter.key(new Source.CategorySource(item.path()))));
        return keys;
    }
}
