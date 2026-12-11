package dev.guidedmapping.core.suggest;

import dev.guidedmapping.connector.api.model.AspectItem;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TypeItem;
import dev.guidedmapping.core.model.ContentTypeRow;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.ReviewStatus;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Rule suggestions for the groups of one suggestion run: one card per group, from its first source in the
 * order location, type, tag, category. A group without sources gets no card.
 */
public final class RuleSuggester {

    public static final String DATE_FORMAT = "yyyy-MM-dd";
    public static final String DATETIME_FORMAT = "yyyy-MM-dd'T'HH:mm:ssXXX";

    public List<WorkingMapping> suggest(RepositorySchema schema, List<Group> set, String createdDateProperty) {
        List<WorkingMapping> result = new ArrayList<>();
        int next = 1;
        for (Group group : set) {
            Optional<Source> first = firstSource(group);
            if (first.isEmpty()) {
                continue;
            }
            Source source = first.get();
            List<PropertyRow> rows = new ArrayList<>();
            rows.add(ContentTypeRow.build(group.name(), source, set));
            String repositoryType =
                    ContentTypeRow.repositoryType(group.name(), source, set).orElse(null);
            rows.addAll(propertyRows(schema, repositoryType, createdDateProperty));
            result.add(new WorkingMapping(
                    "new-" + next++,
                    group.name(),
                    source,
                    rows,
                    List.of(),
                    ReviewStatus.SUGGESTED,
                    reasonKey(source),
                    Map.of("source", display(schema, source), "target", group.name()),
                    null,
                    0));
        }
        return result;
    }

    private static Optional<Source> firstSource(Group group) {
        for (Class<?> kind : List.of(
                Source.LocationSource.class,
                Source.TypeSource.class,
                Source.TagSource.class,
                Source.CategorySource.class)) {
            for (Source source : group.sources()) {
                if (kind.isInstance(source)) {
                    return Optional.of(source);
                }
            }
        }
        return Optional.empty();
    }

    private static String reasonKey(Source source) {
        return switch (source) {
            case Source.LocationSource location -> "reason.location";
            case Source.TypeSource type -> "reason.type";
            case Source.TagSource tag -> "reason.tag";
            case Source.CategorySource category -> "reason.category";
            case Source.PropertySource property -> "reason.property";
        };
    }

    private static String display(RepositorySchema schema, Source source) {
        return switch (source) {
            case Source.LocationSource location ->
                schema.locations().stream()
                        .filter(item -> item.path().equals(location.path()))
                        .map(LocationItem::display)
                        .findFirst()
                        .orElse(location.path());
            case Source.TypeSource type -> type.contentType();
            case Source.TagSource tag -> tag.tag();
            case Source.CategorySource category -> category.path();
            case Source.PropertySource property -> property.property() + " = " + property.value();
        };
    }

    /**
     * The created date, then the properties of the repository type, of its parent types in the schema, and
     * of their mandatory aspects. A row whose target property name is already used is left out.
     */
    static List<PropertyRow> propertyRows(RepositorySchema schema, String repositoryType, String createdDateProperty) {
        List<String> qnames = new ArrayList<>();
        qnames.add(createdDateProperty);
        if (repositoryType != null) {
            Set<String> aspects = new LinkedHashSet<>();
            Set<String> seen = new HashSet<>();
            String current = repositoryType;
            while (current != null && seen.add(current)) {
                String qname = current;
                Optional<TypeItem> type = schema.types().stream()
                        .filter(item -> item.qname().equals(qname))
                        .findFirst();
                if (type.isEmpty()) {
                    break;
                }
                qnames.addAll(type.get().properties());
                aspects.addAll(type.get().mandatoryAspects());
                current = type.get().parent();
            }
            for (String aspect : aspects) {
                schema.aspects().stream()
                        .filter(item -> item.qname().equals(aspect))
                        .map(AspectItem::properties)
                        .forEach(qnames::addAll);
            }
        }
        List<PropertyRow> rows = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (String qname : qnames) {
            Optional<PropertyItem> property = schema.properties().stream()
                    .filter(item -> item.qname().equals(qname))
                    .findFirst();
            if (property.isEmpty()) {
                continue;
            }
            String target = TargetPropertyNames.of(property.get());
            if (used.add(target)) {
                DataType type = property.get().dataType();
                rows.add(PropertyRow.of(qname, target, type, defaultFormat(type)));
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
