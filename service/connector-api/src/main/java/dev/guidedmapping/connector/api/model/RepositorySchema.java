package dev.guidedmapping.connector.api.model;

import java.util.List;

public record RepositorySchema(
        List<LocationItem> locations,
        List<TypeItem> types,
        List<AspectItem> aspects,
        List<PropertyItem> properties,
        List<TagItem> tags,
        List<CategoryItem> categories,
        List<CapHit> caps,
        boolean approximateTotals) {

    public RepositorySchema {
        locations = List.copyOf(locations);
        types = List.copyOf(types);
        aspects = List.copyOf(aspects);
        properties = List.copyOf(properties);
        tags = List.copyOf(tags);
        categories = List.copyOf(categories);
        caps = List.copyOf(caps);
    }
}
