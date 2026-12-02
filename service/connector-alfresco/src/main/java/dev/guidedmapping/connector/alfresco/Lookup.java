package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.SchemaItem;
import dev.guidedmapping.connector.api.model.TagItem;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/** Finds one location, tag, category or property directly, for values beyond the schema caps. */
final class Lookup {

    private final AlfrescoApi api;

    Lookup(AlfrescoApi api) {
        this.api = api;
    }

    Optional<SchemaItem> find(LookupKind kind, String value) {
        return switch (kind) {
            case LOCATION -> location(value);
            case TAG -> tag(value);
            case CATEGORY -> category(value);
            case PROPERTY -> property(value);
        };
    }

    private Optional<SchemaItem> location(String value) {
        String stored = PathForms.toStored(value);
        HttpResult result =
                api.getRaw(AlfrescoApi.API + "/nodes/-root-", Map.of("relativePath", PathForms.toRelativePath(stored)));
        if (result.status() == 404) {
            return Optional.empty();
        }
        JsonNode node = AlfrescoApi.MAPPER
                .readTree(StatusMapper.requireSuccess(result, "lookup location").body())
                .path("entry");
        if (!node.path("isFolder").asBoolean(false)) {
            return Optional.empty();
        }
        return Optional.of(
                new LocationItem(node.path("id").asText(), stored, PathForms.display(stored), PathForms.depth(stored)));
    }

    private Optional<SchemaItem> tag(String name) {
        HttpResult result =
                api.getRaw(AlfrescoApi.API + "/tags", Map.of("where", "(tag='" + name.replace("'", "") + "')"));
        if (result.status() == 404) {
            return Optional.empty();
        }
        for (JsonNode entry : AlfrescoApi.entries(AlfrescoApi.MAPPER.readTree(
                StatusMapper.requireSuccess(result, "lookup tag").body()))) {
            if (entry.path("entry").path("tag").asText().equalsIgnoreCase(name)) {
                return Optional.of(new TagItem(
                        entry.path("entry").path("id").asText(),
                        entry.path("entry").path("tag").asText()));
            }
        }
        return Optional.empty();
    }

    private Optional<SchemaItem> category(String path) {
        String parentId = "-root-";
        String parentPath = "";
        CategoryItem found = null;
        for (String segment : path.split("/")) {
            if (segment.isEmpty()) {
                continue;
            }
            CategoryItem next = null;
            for (CategoryItem child : CategoryReader.read(
                            api,
                            parentId,
                            parentPath,
                            Integer.MAX_VALUE,
                            parentPath.isEmpty() ? 1 : parentPath.split("/").length + 1)
                    .categories()) {
                String childName = child.path().substring(child.path().lastIndexOf('/') + 1);
                if (childName.equalsIgnoreCase(segment)
                        && child.path().split("/").length
                                == (parentPath.isEmpty() ? 1 : parentPath.split("/").length + 1)) {
                    next = child;
                    break;
                }
            }
            if (next == null) {
                return Optional.empty();
            }
            found = next;
            parentId = next.id();
            parentPath = next.path();
        }
        return Optional.ofNullable(found);
    }

    private Optional<SchemaItem> property(String qname) {
        int colon = qname.indexOf(':');
        if (colon < 0) {
            return Optional.empty();
        }
        String prefix = qname.substring(0, colon + 1);
        for (String collection : new String[] {"/aspects", "/types"}) {
            int skip = 0;
            JsonNode page;
            do {
                page = api.page(AlfrescoApi.API + collection, Map.of(), skip);
                for (JsonNode entry : AlfrescoApi.entries(page)) {
                    String id = entry.path("entry").path("id").asText();
                    if (!id.startsWith(prefix)) {
                        continue;
                    }
                    JsonNode detail = api.get(AlfrescoApi.API + collection + "/" + id, Map.of())
                            .path("entry");
                    for (JsonNode property : detail.path("properties")) {
                        if (property.path("id").asText().equals(qname)) {
                            PropertyOwner.Kind kind =
                                    collection.equals("/types") ? PropertyOwner.Kind.TYPE : PropertyOwner.Kind.ASPECT;
                            return Optional.of(SchemaReader.property(
                                    property, new PropertyOwner(kind, id), ModelTokenisation.read(api)));
                        }
                    }
                }
                skip += api.settings().limits().pageSize();
            } while (AlfrescoApi.hasMore(page));
        }
        return Optional.empty();
    }
}
