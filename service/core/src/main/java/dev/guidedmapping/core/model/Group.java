package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * A set of schema sources that the user wants to map to one target content type. The name is the target
 * content type name. Sources are hints for the suggestions; only the mapping cards decide which items are
 * mapped. Groups live in the browser and reach the server inside requests only.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Group(
        String name,
        GroupOrigin origin,
        boolean ticked,
        List<Source> sources,
        String repositoryType,
        String reason,
        boolean suggestionsDone) {

    public Group {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    /** A rule group: not ticked, no suggestions yet. */
    public static Group rules(String name, List<Source> sources, String repositoryType) {
        return new Group(name, GroupOrigin.RULES, false, sources, repositoryType, null, false);
    }

    public Group withName(String newName) {
        return new Group(newName, origin, ticked, sources, repositoryType, reason, suggestionsDone);
    }

    public Group withSources(List<Source> newSources, String newRepositoryType) {
        return new Group(name, origin, ticked, newSources, newRepositoryType, reason, suggestionsDone);
    }
}
