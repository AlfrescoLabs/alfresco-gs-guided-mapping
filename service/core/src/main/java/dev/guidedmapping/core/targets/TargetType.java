package dev.guidedmapping.core.targets;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.core.suggest.NameNormaliser;
import java.util.List;

/** A governance content type from {@code targets.yml}. */
public record TargetType(
        String name, List<String> synonyms, List<String> repositoryTypes, List<TargetProperty> properties) {

    public TargetType {
        synonyms = List.copyOf(synonyms);
        repositoryTypes = List.copyOf(repositoryTypes);
        properties = List.copyOf(properties);
    }

    /** True when a normalised name equals the normalised target name or one of its synonyms. */
    public boolean matchesName(String normalisedName) {
        if (normalisedName.isEmpty()) {
            return false;
        }
        if (NameNormaliser.normalise(name).equals(normalisedName)) {
            return true;
        }
        return synonyms.stream()
                .anyMatch(synonym -> NameNormaliser.normalise(synonym).equals(normalisedName));
    }

    public record TargetProperty(String name, String title, DataType dataType) {}
}
