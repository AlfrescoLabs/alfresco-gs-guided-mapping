package dev.guidedmapping.core.groups;

import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.GroupNames;
import dev.guidedmapping.core.model.Source;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The groups that the rules propose after a schema read: one per document type, per location one level
 * below its root, per first-level category (without the default roots of the connector) and per tag, in
 * this order. Groups with the same name merge; the first one gives the name, and the first type is the
 * repository type of the group.
 */
public final class RuleGroups {

    public List<Group> build(RepositorySchema schema, List<String> defaultCategoryRoots) {
        List<Candidate> candidates = new ArrayList<>();
        for (TypeItem type : schema.types()) {
            if (type.document()) {
                String name = type.title().equals(type.qname()) ? localPart(type.qname()) : type.title();
                candidates.add(new Candidate(name, new Source.TypeSource(type.qname()), type.qname()));
            }
        }
        for (LocationItem location : schema.locations()) {
            if (location.depth() == 1) {
                candidates.add(new Candidate(
                        lastSegment(location.display()), new Source.LocationSource(location.path(), true), null));
            }
        }
        for (CategoryItem category : schema.categories()) {
            if (category.parentId() == null && !defaultCategoryRoots.contains(category.path())) {
                candidates.add(new Candidate(category.path(), new Source.CategorySource(category.path()), null));
            }
        }
        for (TagItem tag : schema.tags()) {
            candidates.add(new Candidate(tag.name(), new Source.TagSource(tag.name()), null));
        }

        Map<String, Builder> merged = new LinkedHashMap<>();
        for (Candidate candidate : candidates) {
            String name = GroupNames.clean(candidate.name());
            if (!GroupNames.valid(name)) {
                continue;
            }
            Builder builder = merged.computeIfAbsent(GroupNames.key(name), key -> new Builder(name));
            if (!builder.sources.contains(candidate.source())) {
                builder.sources.add(candidate.source());
            }
            if (builder.repositoryType == null && candidate.type() != null) {
                builder.repositoryType = candidate.type();
            }
        }
        return merged.values().stream()
                .map(builder -> Group.rules(builder.name, builder.sources, builder.repositoryType))
                .toList();
    }

    private record Candidate(String name, Source source, String type) {}

    private static final class Builder {
        final String name;
        final List<Source> sources = new ArrayList<>();
        String repositoryType;

        Builder(String name) {
            this.name = name;
        }
    }

    private static String localPart(String qname) {
        int colon = qname.indexOf(':');
        return colon < 0 ? qname : qname.substring(colon + 1);
    }

    private static String lastSegment(String display) {
        int slash = display.lastIndexOf(" / ");
        return slash < 0 ? display : display.substring(slash + 3);
    }
}
