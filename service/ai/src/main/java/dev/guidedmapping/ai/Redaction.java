package dev.guidedmapping.ai;

import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.GroupNames;
import dev.guidedmapping.core.model.GroupOrigin;
import dev.guidedmapping.core.model.Source;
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
 *
 * <p>Group names of rule and AI groups are redacted too: a name with the key of one of its redacted sources
 * is sent as that placeholder, and every other redacted name inside it is replaced word by word. Names typed
 * by the user are sent as typed. Target content types in operations are restored with the group spelling.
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

    /** Group key to the sent group name, and sent group name to the real one. */
    private final Map<String, String> groupsSent = new HashMap<>();

    private final Map<String, String> groupsReal = new HashMap<>();

    private Redaction(boolean enabled) {
        this.enabled = enabled;
    }

    public static Redaction none() {
        return new Redaction(false);
    }

    public static Redaction of(RepositorySchema schema, boolean enabled) {
        return of(schema, List.of(), enabled);
    }

    public static Redaction of(RepositorySchema schema, List<Group> groups, boolean enabled) {
        Redaction redaction = new Redaction(enabled);
        if (enabled) {
            redaction.build(schema);
            redaction.buildGroups(groups);
        }
        return redaction;
    }

    private void buildGroups(List<Group> groups) {
        // Longest names first, so a long name is replaced before a shorter name inside it.
        List<Map.Entry<String, String>> words = tokens.entrySet().stream()
                .map(entry -> Map.entry(entry.getValue(), entry.getKey()))
                .sorted(Comparator.comparingInt((Map.Entry<String, String> entry) ->
                                entry.getKey().length())
                        .reversed())
                .toList();
        for (Group group : groups) {
            if (group.origin() == GroupOrigin.USER) {
                continue;
            }
            String sent = sourcePlaceholder(group);
            if (sent == null) {
                sent = group.name();
                for (Map.Entry<String, String> word : words) {
                    sent = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(word.getKey()) + "(?![\\p{L}\\p{N}])")
                            .matcher(sent)
                            .replaceAll(Matcher.quoteReplacement(word.getValue()));
                }
            }
            if (!sent.equals(group.name())) {
                groupsSent.put(GroupNames.key(group.name()), sent);
                groupsReal.put(sent, group.name());
            }
        }
    }

    /** The placeholder of a redacted source whose name has the key of the group name, or null. */
    private String sourcePlaceholder(Group group) {
        String key = GroupNames.key(group.name());
        for (Source source : group.sources()) {
            String name;
            String placeholder;
            switch (source) {
                case Source.TagSource tag -> {
                    name = tag.tag();
                    placeholder = tags.get(name);
                }
                case Source.CategorySource category -> {
                    name = category.path();
                    placeholder = categories.get(name);
                }
                case Source.LocationSource location -> {
                    name = location.path().substring(location.path().lastIndexOf('/') + 1);
                    String sentPath = folders.getOrDefault(location.path(), location.path());
                    String sentName = sentPath.substring(sentPath.lastIndexOf('/') + 1);
                    placeholder = sentName.equals(name) ? null : sentName;
                }
                default -> {
                    name = null;
                    placeholder = null;
                }
            }
            if (placeholder != null && GroupNames.key(name).equals(key)) {
                return placeholder;
            }
        }
        return null;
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

    /** The sent form of a group name or of the target content type of a mapping. */
    public String group(String name) {
        return enabled ? groupsSent.getOrDefault(GroupNames.key(name), name) : name;
    }

    /** The real group name for a sent target content type: the group spelling, else token by token. */
    public String restoreGroupName(String sent) {
        if (!enabled || sent == null) {
            return sent;
        }
        String real = groupsReal.get(sent);
        return real != null ? real : reverseText(sent);
    }

    /** Replaces placeholder values in every string field of the node, in place. */
    public JsonNode reverse(JsonNode node) {
        if (!enabled) {
            return node;
        }
        if (node instanceof ObjectNode object) {
            for (String name : List.copyOf(object.propertyNames())) {
                JsonNode child = object.get(name);
                if (child.isString() && name.equals("targetContentType")) {
                    object.put(name, restoreGroupName(child.asString()));
                } else if (child.isString()) {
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
