package dev.guidedmapping.ai;

import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TagItem;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Placeholders for names the AI must not see ({@code AI_REDACT_NAMES}): the own name of every folder deeper
 * than 2 levels ({@code L<n>}), tag names ({@code T<n>}) and category paths ({@code C<n>}). The map lives for
 * one request; it is applied to structured fields only and reversed on the operations and the reply.
 */
public final class Redaction {

    private static final Pattern TOKEN = Pattern.compile("\\b[LTC][0-9]+\\b");

    private final boolean enabled;
    /** Sent value to original value: whole folder paths, tag names, category paths. */
    private final Map<String, String> reverse = new HashMap<>();
    /** Placeholder token to original name, for the reply text. */
    private final Map<String, String> tokens = new HashMap<>();

    private final Map<String, String> folders = new LinkedHashMap<>();
    private final Map<String, String> tags = new HashMap<>();
    private final Map<String, String> categories = new HashMap<>();

    private Redaction(boolean enabled) {
        this.enabled = enabled;
    }

    public static Redaction none() {
        return new Redaction(false);
    }

    public static Redaction of(RepositorySchema schema, boolean enabled) {
        Redaction redaction = new Redaction(enabled);
        if (enabled) {
            redaction.build(schema);
        }
        return redaction;
    }

    private void build(RepositorySchema schema) {
        int folder = 0;
        List<LocationItem> byPath = schema.locations().stream()
                .sorted(Comparator.comparing(LocationItem::path))
                .toList();
        for (LocationItem location : byPath) {
            String path = location.path();
            int slash = path.lastIndexOf('/');
            String parent = slash <= 0 ? "" : path.substring(0, slash);
            String sentParent = folders.getOrDefault(parent, parent);
            String name = path.substring(slash + 1);
            String sentName = name;
            if (location.depth() > 2) {
                folder++;
                sentName = "L" + folder;
                tokens.put(sentName, name);
            }
            String sent = sentParent + "/" + sentName;
            folders.put(path, sent);
            reverse.put(sent, path);
        }
        int tag = 0;
        for (TagItem item : schema.tags()) {
            tag++;
            String sent = "T" + tag;
            tags.put(item.name(), sent);
            reverse.put(sent, item.name());
            tokens.put(sent, item.name());
        }
        int category = 0;
        for (CategoryItem item : schema.categories()) {
            category++;
            String sent = "C" + category;
            categories.put(item.path(), sent);
            reverse.put(sent, item.path());
            tokens.put(sent, item.path());
        }
    }

    public boolean enabled() {
        return enabled;
    }

    public String folder(String path) {
        return enabled ? folders.getOrDefault(path, path) : path;
    }

    public String tag(String name) {
        return enabled ? tags.getOrDefault(name, name) : name;
    }

    public String category(String path) {
        return enabled ? categories.getOrDefault(path, path) : path;
    }

    /** Replaces placeholder values in every string field of the node, in place. */
    public JsonNode reverse(JsonNode node) {
        if (!enabled) {
            return node;
        }
        if (node instanceof ObjectNode object) {
            for (String name : List.copyOf(object.propertyNames())) {
                JsonNode child = object.get(name);
                if (child.isString()) {
                    object.put(name, reverse.getOrDefault(child.asString(), child.asString()));
                } else {
                    reverse(child);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                JsonNode child = array.get(i);
                if (child.isString()) {
                    array.set(i, array.stringNode(reverse.getOrDefault(child.asString(), child.asString())));
                } else {
                    reverse(child);
                }
            }
        }
        return node;
    }

    /** Replaces placeholder tokens in free text with the original names. */
    public String reverseText(String text) {
        if (!enabled || text == null) {
            return text;
        }
        Matcher matcher = TOKEN.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String original = tokens.getOrDefault(matcher.group(), matcher.group());
            matcher.appendReplacement(result, Matcher.quoteReplacement(original));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
