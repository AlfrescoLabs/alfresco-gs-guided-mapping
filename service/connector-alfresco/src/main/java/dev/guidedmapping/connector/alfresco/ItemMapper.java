package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.connector.api.model.TagItem;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/** Turns a search entry into a {@link SampleItem}. Tag ids are resolved to names. */
final class ItemMapper {

    static final String TAG_CACHE_KEY = "alfresco.tagNames";

    private final AlfrescoApi api;
    private final Map<String, String> tagNames;

    @SuppressWarnings("unchecked")
    ItemMapper(AlfrescoApi api, List<TagItem> schemaTags) {
        this.api = api;
        this.tagNames = api.settings()
                .session()
                .computeIfAbsent(TAG_CACHE_KEY, key -> new java.util.concurrent.ConcurrentHashMap<String, String>());
        schemaTags.forEach(tag -> tagNames.putIfAbsent(tag.id(), tag.name()));
    }

    SampleItem map(JsonNode node, long weight) {
        Map<String, Object> properties = new LinkedHashMap<>();
        JsonNode props = node.path("properties");
        for (Iterator<Map.Entry<String, JsonNode>> it = props.properties().iterator(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> field = it.next();
            properties.put(field.getKey(), value(field.getValue()));
        }
        properties.put("cm:name", node.path("name").asText());
        put(properties, "cm:created", node.path("createdAt"));
        put(properties, "cm:modified", node.path("modifiedAt"));
        put(properties, "cm:creator", node.path("createdByUser").path("id"));
        String parent = PathForms.fromSearchPath(node.path("path").path("name").asText());
        String stored = (parent.endsWith("/") ? parent : parent + "/")
                + node.path("name").asText();
        List<String> aspects = new ArrayList<>();
        node.path("aspectNames").forEach(aspect -> aspects.add(aspect.asText()));
        List<String> tags = new ArrayList<>();
        for (JsonNode id : props.path("cm:taggable")) {
            tagName(nodeId(id.asText())).ifPresent(tags::add);
        }
        List<String> categories = new ArrayList<>();
        props.path("cm:categories").forEach(id -> categories.add(nodeId(id.asText())));
        return new SampleItem(
                node.path("id").asText(),
                node.path("name").asText(),
                stored,
                node.path("nodeType").asText(),
                aspects,
                tags,
                categories,
                properties,
                weight);
    }

    private Optional<String> tagName(String id) {
        String cached = tagNames.get(id);
        if (cached != null) {
            return Optional.of(cached);
        }
        var result = api.getRaw(AlfrescoApi.API + "/tags/" + id, Map.of());
        if (!result.isSuccess()) {
            return Optional.empty();
        }
        String name = AlfrescoApi.MAPPER
                .readTree(result.body())
                .path("entry")
                .path("tag")
                .asText();
        tagNames.put(id, name);
        return Optional.of(name);
    }

    /** Node reference values can come as {@code workspace://SpacesStore/<id>}; the id is kept. */
    static String nodeId(String value) {
        int slash = value.lastIndexOf('/');
        return slash < 0 ? value : value.substring(slash + 1);
    }

    private static void put(Map<String, Object> properties, String qname, JsonNode value) {
        if (!value.isMissingNode() && !value.isNull()) {
            properties.put(qname, value.asText());
        }
    }

    private static Object value(JsonNode value) {
        if (value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.numberValue();
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        if (value.isArray()) {
            List<Object> list = new ArrayList<>();
            value.forEach(item -> list.add(value(item)));
            return list;
        }
        if (value.isObject()) {
            // Structured values (for example content data) are not mappable; keep their JSON text.
            return value.toString();
        }
        return value.asText();
    }
}
