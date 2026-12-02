package dev.guidedmapping.core.model;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.core.suggest.NameNormaliser;
import dev.guidedmapping.core.targets.TargetType;
import java.util.Collection;
import java.util.Optional;

/** Builds row 0 of a mapping: a constant that names the repository type standing for the target. */
public final class ContentTypeRow {

    private ContentTypeRow() {}

    public static PropertyRow build(TargetType target, Collection<String> repositoryTypeQNames) {
        return new PropertyRow(
                sourceProperty(target, repositoryTypeQNames),
                PropertyRow.CONTENT_TYPE,
                DataType.STRING,
                null,
                Boolean.TRUE);
    }

    static String sourceProperty(TargetType target, Collection<String> repositoryTypeQNames) {
        if (!target.repositoryTypes().isEmpty()) {
            return target.repositoryTypes().get(0);
        }
        return linkedByName(target, repositoryTypeQNames).orElse(target.name());
    }

    /** The repository type linked to a target by name (first by QName when several match). */
    public static Optional<String> linkedByName(TargetType target, Collection<String> repositoryTypeQNames) {
        return repositoryTypeQNames.stream()
                .filter(qname -> target.matchesName(NameNormaliser.normalise(qname)))
                .sorted()
                .findFirst();
    }
}
