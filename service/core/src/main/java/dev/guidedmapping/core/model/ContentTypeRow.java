package dev.guidedmapping.core.model;

import dev.guidedmapping.connector.api.model.DataType;
import java.util.List;
import java.util.Optional;

/**
 * Builds row 0 of a mapping: a constant that names the repository type standing for the target content
 * type. The repository type of a mapping is the type of its type source, else the {@code repositoryType}
 * of its group; without one, the row names the target content type itself.
 */
public final class ContentTypeRow {

    private ContentTypeRow() {}

    public static PropertyRow build(String targetContentType, Source source, List<Group> groups) {
        return new PropertyRow(
                repositoryType(targetContentType, source, groups).orElse(targetContentType),
                PropertyRow.CONTENT_TYPE,
                DataType.STRING,
                null,
                Boolean.TRUE);
    }

    /** The repository type of a mapping: its type source, else the {@code repositoryType} of its group. */
    public static Optional<String> repositoryType(String targetContentType, Source source, List<Group> groups) {
        if (source instanceof Source.TypeSource type) {
            return Optional.of(type.contentType());
        }
        return GroupNames.find(groups, targetContentType).map(Group::repositoryType);
    }
}
