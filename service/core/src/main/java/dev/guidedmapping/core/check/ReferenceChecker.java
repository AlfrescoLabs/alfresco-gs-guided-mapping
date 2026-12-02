package dev.guidedmapping.core.check;

import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.SchemaItem;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.core.model.Source;
import java.util.Optional;

/**
 * Resolves sources and properties against the schema read, then the lookup cache, then a direct
 * connector lookup (whose result is cached). Row 0 is never resolved as a property.
 */
public final class ReferenceChecker {

    private final CheckContext context;
    private final SchemaIndex index;
    private final boolean allowLookups;

    public ReferenceChecker(CheckContext context, SchemaIndex index, boolean allowLookups) {
        this.context = context;
        this.index = index;
        this.allowLookups = allowLookups;
    }

    /** A resolved source; {@code item} is the location, tag, category or property found, or null for types. */
    public record Resolved(boolean found, SchemaItem item) {
        static Resolved missing() {
            return new Resolved(false, null);
        }
    }

    public Resolved source(Source source) {
        return switch (source) {
            case Source.LocationSource location ->
                index.location(location.path())
                        .<Resolved>map(item -> new Resolved(true, item))
                        .orElseGet(() -> lookup(LookupKind.LOCATION, location.path()));
            case Source.TypeSource type ->
                new Resolved(index.type(type.contentType()).isPresent(), null);
            case Source.TagSource tag ->
                index.tag(tag.tag())
                        .<Resolved>map(item -> new Resolved(true, item))
                        .orElseGet(() -> lookup(LookupKind.TAG, tag.tag()));
            case Source.CategorySource category ->
                index.category(category.path())
                        .<Resolved>map(item -> new Resolved(true, item))
                        .orElseGet(() -> lookup(LookupKind.CATEGORY, category.path()));
            case Source.PropertySource property ->
                property(property.property())
                        .<Resolved>map(item -> new Resolved(true, item))
                        .orElse(Resolved.missing());
        };
    }

    public Optional<PropertyItem> property(String qname) {
        Optional<PropertyItem> known = index.property(qname);
        if (known.isPresent()) {
            return known;
        }
        Resolved resolved = lookup(LookupKind.PROPERTY, qname);
        return resolved.found() && resolved.item() instanceof PropertyItem item ? Optional.of(item) : Optional.empty();
    }

    private Resolved lookup(LookupKind kind, String value) {
        String key = kind + "|" + value;
        SchemaItem cached = context.lookupCache().get(key);
        if (cached != null) {
            return new Resolved(true, cached);
        }
        if (!allowLookups) {
            return Resolved.missing();
        }
        Optional<SchemaItem> found = context.connector().lookup(context.settings(), kind, value);
        found.ifPresent(item -> context.lookupCache().put(key, item));
        return found.map(item -> new Resolved(true, item)).orElse(Resolved.missing());
    }

    static String nodeId(Resolved resolved) {
        return resolved.item() instanceof LocationItem location ? location.nodeId() : null;
    }

    static String categoryId(Resolved resolved) {
        return resolved.item() instanceof CategoryItem category ? category.id() : null;
    }

    static String tagName(Resolved resolved) {
        return resolved.item() instanceof TagItem tag ? tag.name() : null;
    }
}
