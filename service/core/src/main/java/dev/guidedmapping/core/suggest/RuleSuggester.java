package dev.guidedmapping.core.suggest;

import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import dev.guidedmapping.core.model.ContentTypeRow;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.ReviewStatus;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.targets.TargetType;
import dev.guidedmapping.core.targets.TargetTypes;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Suggestions from name matching. Each target type gets at most one suggestion, from a location,
 * then a type, then a label (tags before categories), the first match in schema order.
 */
public final class RuleSuggester {

    public static final String DATE_FORMAT = "yyyy-MM-dd";
    public static final String DATETIME_FORMAT = "yyyy-MM-dd'T'HH:mm:ssXXX";

    public List<WorkingMapping> suggest(RepositorySchema schema, TargetTypes targets) {
        List<WorkingMapping> result = new ArrayList<>();
        List<String> typeNames = schema.types().stream().map(TypeItem::qname).toList();
        int next = 1;
        for (TargetType target : targets.all()) {
            Optional<Suggestion> suggestion =
                    location(schema, target).or(() -> type(schema, target)).or(() -> label(schema, target));
            if (suggestion.isEmpty()) {
                continue;
            }
            List<PropertyRow> rows = new ArrayList<>();
            rows.add(ContentTypeRow.build(target, typeNames));
            rows.addAll(propertyRows(schema, target, typeNames));
            Suggestion found = suggestion.get();
            result.add(new WorkingMapping(
                    "new-" + next++,
                    target.name(),
                    found.source(),
                    rows,
                    List.of(),
                    ReviewStatus.SUGGESTED,
                    found.reasonKey(),
                    Map.of("source", found.display(), "target", target.name()),
                    null,
                    0));
        }
        return result;
    }

    private record Suggestion(Source source, String reasonKey, String display) {}

    private static Optional<Suggestion> location(RepositorySchema schema, TargetType target) {
        for (LocationItem location : schema.locations()) {
            String last = location.path().substring(location.path().lastIndexOf('/') + 1);
            if (target.matchesName(NameNormaliser.normalise(last))) {
                return Optional.of(new Suggestion(
                        new Source.LocationSource(location.path(), true), "reason.location", location.display()));
            }
        }
        return Optional.empty();
    }

    private static Optional<Suggestion> type(RepositorySchema schema, TargetType target) {
        for (TypeItem type : schema.types()) {
            if (target.matchesName(NameNormaliser.normalise(type.qname()))) {
                return Optional.of(new Suggestion(new Source.TypeSource(type.qname()), "reason.type", type.qname()));
            }
        }
        return Optional.empty();
    }

    private static Optional<Suggestion> label(RepositorySchema schema, TargetType target) {
        for (TagItem tag : schema.tags()) {
            if (target.matchesName(NameNormaliser.normalise(tag.name()))) {
                return Optional.of(new Suggestion(new Source.TagSource(tag.name()), "reason.tag", tag.name()));
            }
        }
        for (CategoryItem category : schema.categories()) {
            String last = category.path().substring(category.path().lastIndexOf('/') + 1);
            if (target.matchesName(NameNormaliser.normalise(last))) {
                return Optional.of(
                        new Suggestion(new Source.CategorySource(category.path()), "reason.category", category.path()));
            }
        }
        return Optional.empty();
    }

    /** Rows for target properties that match a candidate: linked types, their mandatory aspects, and common properties. */
    static List<PropertyRow> propertyRows(RepositorySchema schema, TargetType target, List<String> typeNames) {
        Set<String> linked = new LinkedHashSet<>(target.repositoryTypes());
        if (linked.isEmpty()) {
            for (String qname : typeNames.stream().sorted().toList()) {
                if (target.matchesName(NameNormaliser.normalise(qname))) {
                    linked.add(qname);
                }
            }
        }
        Set<String> candidates = new LinkedHashSet<>();
        for (TypeItem type : schema.types()) {
            if (linked.contains(type.qname())) {
                candidates.addAll(type.properties());
                for (String aspect : type.mandatoryAspects()) {
                    schema.aspects().stream()
                            .filter(item -> item.qname().equals(aspect))
                            .forEach(item -> candidates.addAll(item.properties()));
                }
            }
        }
        List<PropertyItem> pool = schema.properties().stream()
                .filter(item ->
                        candidates.contains(item.qname()) || item.owner().kind() == PropertyOwner.Kind.COMMON)
                .toList();
        List<PropertyRow> rows = new ArrayList<>();
        for (TargetType.TargetProperty property : target.properties()) {
            String wanted = NameNormaliser.normalise(property.name());
            for (PropertyItem item : pool) {
                if (NameNormaliser.normalise(item.title()).equals(wanted)
                        || NameNormaliser.normalise(item.qname()).equals(wanted)) {
                    rows.add(PropertyRow.of(
                            item.qname(), property.name(), property.dataType(), defaultFormat(property.dataType())));
                    break;
                }
            }
        }
        return rows;
    }

    public static String defaultFormat(DataType type) {
        return switch (type) {
            case DATE -> DATE_FORMAT;
            case DATETIME -> DATETIME_FORMAT;
            default -> null;
        };
    }
}
