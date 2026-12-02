package dev.guidedmapping.core.check;

import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Fast lookups over a schema read: by path, QName, name, and the type and category hierarchies. */
public final class SchemaIndex {

    private final Map<String, LocationItem> locations = new HashMap<>();
    private final Map<String, TypeItem> types = new HashMap<>();
    private final Map<String, PropertyItem> properties = new HashMap<>();
    private final Map<String, TagItem> tags = new HashMap<>();
    private final Map<String, CategoryItem> categoriesByPath = new HashMap<>();
    private final Map<String, CategoryItem> categoriesById = new HashMap<>();

    public SchemaIndex(RepositorySchema schema) {
        schema.locations().forEach(item -> locations.put(item.path(), item));
        schema.types().forEach(item -> types.put(item.qname(), item));
        schema.properties().forEach(item -> properties.put(item.qname(), item));
        schema.tags().forEach(item -> tags.put(item.name().toLowerCase(Locale.ROOT), item));
        schema.categories().forEach(item -> {
            categoriesByPath.put(item.path().toLowerCase(Locale.ROOT), item);
            categoriesById.put(item.id(), item);
        });
    }

    public Optional<LocationItem> location(String path) {
        return Optional.ofNullable(locations.get(path));
    }

    public Optional<TypeItem> type(String qname) {
        return Optional.ofNullable(types.get(qname));
    }

    public Optional<PropertyItem> property(String qname) {
        return Optional.ofNullable(properties.get(qname));
    }

    public Optional<TagItem> tag(String name) {
        return Optional.ofNullable(tags.get(name.toLowerCase(Locale.ROOT)));
    }

    public Optional<CategoryItem> category(String path) {
        return Optional.ofNullable(categoriesByPath.get(path.toLowerCase(Locale.ROOT)));
    }

    /** True when {@code type} equals {@code ancestor} or is one of its subtypes. */
    public boolean isSameOrSubtype(String type, String ancestor) {
        String current = type;
        Set<String> seen = new HashSet<>();
        while (current != null && seen.add(current)) {
            if (current.equals(ancestor)) {
                return true;
            }
            TypeItem item = types.get(current);
            current = item == null ? null : item.parent();
        }
        return false;
    }

    /** Ids of a category and all its descendants in the schema read. */
    public Set<String> categorySubtree(String categoryId) {
        Set<String> result = new HashSet<>();
        result.add(categoryId);
        boolean added = true;
        while (added) {
            added = false;
            for (CategoryItem item : categoriesById.values()) {
                if (item.parentId() != null && result.contains(item.parentId()) && result.add(item.id())) {
                    added = true;
                }
            }
        }
        return result;
    }

    public static boolean isSameOrUnderPath(String path, String ancestor) {
        return path.equals(ancestor) || path.startsWith(ancestor + "/");
    }

    public List<CategoryItem> categories() {
        return List.copyOf(categoriesById.values());
    }
}
