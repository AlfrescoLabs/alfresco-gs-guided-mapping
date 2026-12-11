package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.model.AspectItem;
import dev.guidedmapping.connector.api.model.CapHit;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.connector.api.model.TypeItem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/** Reads the schema within the caps: locations, types, aspects, properties, tags and categories. */
final class SchemaReader {

    private static final String CONTENT = "cm:content";
    private static final String FOLDER = "cm:folder";

    private final AlfrescoApi api;
    private final ConnectionSettings settings;
    private final SchemaLimits limits;
    private final List<Pattern> excluded;
    private final List<CapHit> caps = new ArrayList<>();

    SchemaReader(AlfrescoApi api) {
        this.api = api;
        this.settings = api.settings();
        this.limits = settings.limits();
        this.excluded =
                settings.excludedNamespaces().stream().map(Pattern::compile).toList();
    }

    RepositorySchema read() {
        List<LocationItem> locations = locations();
        List<JsonNode> typeNodes = models("/types", true);
        List<JsonNode> aspectNodes = models("/aspects", false);
        Set<String> readPrefixes = new LinkedHashSet<>();
        typeNodes.forEach(node -> readPrefixes.add(prefix(node.path("id").asText())));
        aspectNodes.forEach(node -> readPrefixes.add(prefix(node.path("id").asText())));
        Map<String, String> tokenised = ModelTokenisation.read(api);

        Map<String, PropertyItem> properties = new LinkedHashMap<>();
        CommonProperties.ALL.forEach(item -> properties.put(item.qname(), item));
        List<AspectItem> aspects = new ArrayList<>();
        Map<String, Set<String>> aspectProperties = new LinkedHashMap<>();
        for (JsonNode aspect : aspectNodes) {
            String qname = aspect.path("id").asText();
            List<String> own = new ArrayList<>();
            for (JsonNode property : aspect.path("properties")) {
                String id = property.path("id").asText();
                if (keep(id, readPrefixes)) {
                    own.add(id);
                    properties.putIfAbsent(
                            id, property(property, new PropertyOwner(PropertyOwner.Kind.ASPECT, qname), tokenised));
                }
            }
            aspectProperties.put(qname, new HashSet<>(own));
            aspects.add(new AspectItem(qname, aspect.path("title").asText(qname), own));
        }
        List<TypeItem> types = new ArrayList<>();
        Map<String, Set<String>> typeProperties = new LinkedHashMap<>();
        Map<String, String> readParents = new HashMap<>();
        for (JsonNode type : typeNodes) {
            typeProperties.put(type.path("id").asText(), ids(type.path("properties")));
            readParents.put(type.path("id").asText(), type.path("parentId").asText(null));
        }
        Map<String, Optional<String>> fetchedParents = new HashMap<>();
        for (JsonNode type : typeNodes) {
            String qname = type.path("id").asText();
            String parent = type.path("parentId").asText(null);
            List<String> mandatory = new ArrayList<>();
            type.path("mandatoryAspects").forEach(aspect -> mandatory.add(aspect.asText()));
            Set<String> inherited = new HashSet<>(typeProperties.getOrDefault(parent, Set.of()));
            mandatory.forEach(aspect -> inherited.addAll(aspectProperties.getOrDefault(aspect, Set.of())));
            List<String> own = new ArrayList<>();
            for (JsonNode property : type.path("properties")) {
                String id = property.path("id").asText();
                if (!keep(id, readPrefixes) || inherited.contains(id)) {
                    continue;
                }
                own.add(id);
                properties.putIfAbsent(
                        id, property(property, new PropertyOwner(PropertyOwner.Kind.TYPE, qname), tokenised));
            }
            types.add(new TypeItem(
                    qname,
                    type.path("title").asText(qname),
                    parent,
                    mandatory,
                    own,
                    isDocument(qname, readParents, fetchedParents)));
        }
        List<TagItem> tags = tags();
        CategoryReader.Result categories =
                CategoryReader.read(api, "-root-", "", limits.maxCategoryNodes(), limits.maxCategoryDepth());
        if (categories.cutAtLevel() != null) {
            caps.add(new CapHit(CapHit.Cap.CATEGORIES, limits.maxCategoryNodes(), categories.cutAtLevel()));
        }
        return new RepositorySchema(
                locations,
                types,
                aspects,
                List.copyOf(properties.values()),
                tags,
                categories.categories(),
                caps,
                false);
    }

    private List<LocationItem> locations() {
        Map<String, LocationItem> found = new LinkedHashMap<>();
        for (int depth = 1; depth <= limits.maxFolderDepth(); depth++) {
            for (String root : settings.locationRoots()) {
                String query = "PATH:\"" + root + "/*".repeat(depth) + "\" AND TYPE:\"cm:folder\"";
                int skip = 0;
                JsonNode page;
                do {
                    var body = AlfrescoApi.query(query, limits.pageSize(), skip);
                    body.putArray("include").add("path");
                    page = api.search(body);
                    for (JsonNode entry : AlfrescoApi.entries(page)) {
                        JsonNode node = entry.path("entry");
                        String id = node.path("id").asText();
                        if (found.containsKey(id)) {
                            continue;
                        }
                        if (found.size() >= limits.maxFolders()) {
                            caps.add(new CapHit(CapHit.Cap.FOLDERS, limits.maxFolders(), depth));
                            return List.copyOf(found.values());
                        }
                        String stored = PathForms.fromSearchPath(
                                        node.path("path").path("name").asText()) + "/"
                                + node.path("name").asText();
                        // The loop depth is the depth below the queried root, also for a custom root.
                        found.put(id, new LocationItem(id, stored, PathForms.display(stored), depth));
                    }
                    skip += limits.pageSize();
                } while (AlfrescoApi.hasMore(page));
            }
        }
        return List.copyOf(found.values());
    }

    /**
     * Types or aspects of models that are not excluded, with their properties. The list gives the model of
     * each item, so excluded items cost no extra call. Types are read one by one, because only the single
     * item has {@code mandatoryAspects}; an aspect is read one by one only when the list has no properties.
     */
    private List<JsonNode> models(String collection, boolean details) {
        List<JsonNode> result = new ArrayList<>();
        int skip = 0;
        JsonNode page;
        do {
            page = api.page(AlfrescoApi.API + collection, Map.of("include", "properties"), skip);
            for (JsonNode entry : AlfrescoApi.entries(page)) {
                JsonNode node = entry.path("entry");
                if (isExcluded(node.path("model").path("namespaceUri").asText(""))) {
                    continue;
                }
                if (details || !node.path("properties").isArray()) {
                    node = api.get(
                                    AlfrescoApi.API + collection + "/"
                                            + node.path("id").asText(),
                                    Map.of())
                            .path("entry");
                }
                result.add(node);
            }
            skip += limits.pageSize();
        } while (AlfrescoApi.hasMore(page));
        return result;
    }

    /**
     * Follows the parent types up to {@code cm:content} (a document type) or {@code cm:folder}. Parents in
     * the read models come from the list; a parent in a skipped model is read once with
     * {@code GET /types/{id}}. The two stop types are checked before any call.
     */
    private boolean isDocument(
            String qname, Map<String, String> readParents, Map<String, Optional<String>> fetchedParents) {
        Set<String> seen = new HashSet<>();
        String current = qname;
        while (current != null && !current.isEmpty() && seen.add(current)) {
            if (current.equals(CONTENT)) {
                return true;
            }
            if (current.equals(FOLDER)) {
                return false;
            }
            current = readParents.containsKey(current)
                    ? readParents.get(current)
                    : fetchedParents.computeIfAbsent(current, this::fetchParent).orElse(null);
        }
        return false;
    }

    private Optional<String> fetchParent(String qname) {
        JsonNode entry = api.get(AlfrescoApi.API + "/types/" + qname, Map.of()).path("entry");
        return Optional.ofNullable(entry.path("parentId").asText(null));
    }

    private List<TagItem> tags() {
        List<TagItem> tags = new ArrayList<>();
        int skip = 0;
        JsonNode page;
        do {
            page = api.page(AlfrescoApi.API + "/tags", Map.of(), skip);
            for (JsonNode entry : AlfrescoApi.entries(page)) {
                if (tags.size() >= limits.maxTags()) {
                    caps.add(new CapHit(CapHit.Cap.TAGS, limits.maxTags(), null));
                    return tags;
                }
                tags.add(new TagItem(
                        entry.path("entry").path("id").asText(),
                        entry.path("entry").path("tag").asText()));
            }
            skip += limits.pageSize();
        } while (AlfrescoApi.hasMore(page));
        return tags;
    }

    private boolean isExcluded(String namespaceUri) {
        return excluded.stream()
                .anyMatch(pattern -> pattern.matcher(namespaceUri).matches());
    }

    private static boolean keep(String propertyId, Set<String> readPrefixes) {
        return readPrefixes.contains(prefix(propertyId));
    }

    private static String prefix(String qname) {
        int colon = qname.indexOf(':');
        return colon < 0 ? "" : qname.substring(0, colon);
    }

    private static Set<String> ids(JsonNode properties) {
        Set<String> ids = new HashSet<>();
        properties.forEach(property -> ids.add(property.path("id").asText()));
        return ids;
    }

    static PropertyItem property(JsonNode property, PropertyOwner owner, Map<String, String> tokenised) {
        String id = property.path("id").asText();
        String type = property.path("dataType").asText("d:text");
        return new PropertyItem(
                id,
                property.path("title").asText(id),
                DataTypes.of(type),
                type,
                owner,
                tokenised.getOrDefault(id, "true"));
    }

    static List<CategoryItem> subtree(AlfrescoApi api, CategoryItem root) {
        SchemaLimits limits = api.settings().limits();
        return CategoryReader.read(api, root.id(), root.path(), limits.maxCategoryNodes(), Integer.MAX_VALUE)
                .categories();
    }
}
