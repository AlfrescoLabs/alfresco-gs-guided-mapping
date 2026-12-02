package dev.guidedmapping.core.targets;

import java.util.List;
import java.util.Optional;

/** The configured target content types, in file order. */
public record TargetTypes(List<TargetType> all) {

    public TargetTypes {
        all = List.copyOf(all);
    }

    public Optional<TargetType> byName(String name) {
        return all.stream().filter(target -> target.name().equals(name)).findFirst();
    }
}
