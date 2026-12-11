package dev.guidedmapping.ai;

import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds the prompt within the input budget. Groups, repository types and the current mappings are always
 * sent. When the prompt is too large, the schema is trimmed in this order: folders deeper than 2 levels,
 * then labels, then properties not owned by a type; then folders at depth 1 and 2 are kept in schema order
 * until the budget is full. Chat history keeps the most recent turns that fit. The groups prompt also cuts
 * unticked category and tag groups after the label step, then fills them back in list order while they fit.
 */
public final class PromptBuilder {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final int inputTokens;
    private final String format;
    private final String suggestTemplate;
    private final String chatTemplate;
    private final String groupsTemplate;

    public PromptBuilder(int inputTokens) {
        this(
                inputTokens,
                resource("prompts/format.txt"),
                resource("prompts/suggest.st"),
                resource("prompts/chat.st"),
                resource("prompts/groups.st"));
    }

    PromptBuilder(int inputTokens, String format, String suggestTemplate, String chatTemplate, String groupsTemplate) {
        this.inputTokens = inputTokens;
        this.format = format;
        this.suggestTemplate = suggestTemplate;
        this.chatTemplate = chatTemplate;
        this.groupsTemplate = groupsTemplate;
    }

    /** The rendered prompt; {@code tooLarge} means no call is made (reason {@code schema-too-large}). */
    public record Prompt(String text, boolean trimmed, boolean tooLarge, Redaction redaction) {}

    /** Characters / 3.5 plus a 15 % margin, rounded up. */
    public static int estimate(String text) {
        return (int) Math.ceil(text.length() / 3.5 * 1.15);
    }

    public Prompt suggest(AiContext context) {
        return build(context, suggestTemplate, null, List.of());
    }

    public Prompt chat(AiContext context, String message, List<ChatTurn> history) {
        return build(context, chatTemplate, message == null ? "" : message, history == null ? List.of() : history);
    }

    private Prompt build(AiContext context, String template, String message, List<ChatTurn> history) {
        Redaction redaction = Redaction.of(context.schema(), context.groups(), context.redactNames());
        RepositorySchema schema = context.schema();
        List<LocationItem> folders = new ArrayList<>(schema.locations());
        List<PropertyItem> properties = new ArrayList<>(schema.properties());
        boolean labels = true;
        boolean trimmed = false;

        String text = render(template, context, redaction, folders, properties, labels, message, List.of());
        if (estimate(text) > inputTokens) {
            trimmed = true;
            folders.removeIf(folder -> folder.depth() > 2);
            text = render(template, context, redaction, folders, properties, labels, message, List.of());
        }
        if (estimate(text) > inputTokens) {
            labels = false;
            text = render(template, context, redaction, folders, properties, labels, message, List.of());
        }
        if (estimate(text) > inputTokens) {
            properties.removeIf(property -> property.owner().kind() != PropertyOwner.Kind.TYPE);
            text = render(template, context, redaction, folders, properties, labels, message, List.of());
        }
        if (estimate(text) > inputTokens) {
            String minimal = render(template, context, redaction, List.of(), List.of(), false, message, List.of());
            if (estimate(minimal) > inputTokens) {
                return new Prompt(minimal, true, true, redaction);
            }
            // Keep depth 1 and 2 folders in schema order while they fit.
            List<LocationItem> kept = new ArrayList<>();
            for (LocationItem folder : folders) {
                kept.add(folder);
                String candidate = render(template, context, redaction, kept, properties, false, message, List.of());
                if (estimate(candidate) > inputTokens) {
                    kept.removeLast();
                    break;
                }
            }
            folders = kept;
            text = render(template, context, redaction, folders, properties, false, message, List.of());
            if (estimate(text) > inputTokens) {
                properties = List.of();
                text = render(template, context, redaction, folders, properties, false, message, List.of());
            }
            labels = false;
        }
        // History: the most recent turns that still fit.
        List<ChatTurn> kept = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0; i--) {
            kept.addFirst(history.get(i));
            String candidate = render(template, context, redaction, folders, properties, labels, message, kept);
            if (estimate(candidate) > inputTokens) {
                kept.removeFirst();
                break;
            }
        }
        if (!kept.isEmpty()) {
            text = render(template, context, redaction, folders, properties, labels, message, kept);
        }
        return new Prompt(text, trimmed, false, redaction);
    }

    /** The groups prompt: the current groups and the schema names, trimmed like the other prompts. */
    public Prompt groups(AiGroupContext context) {
        Redaction redaction = Redaction.of(context.schema(), context.groups(), context.redactNames());
        RepositorySchema schema = context.schema();
        List<LocationItem> folders = new ArrayList<>(schema.locations());
        List<PropertyItem> properties = new ArrayList<>(schema.properties());
        List<Group> groups = new ArrayList<>(context.groups());
        boolean labels = true;
        boolean trimmed = false;

        String text = renderGroups(context, redaction, groups, folders, properties, labels);
        if (estimate(text) > inputTokens) {
            trimmed = true;
            folders.removeIf(folder -> folder.depth() > 2);
            text = renderGroups(context, redaction, groups, folders, properties, labels);
        }
        if (estimate(text) > inputTokens) {
            labels = false;
            text = renderGroups(context, redaction, groups, folders, properties, labels);
        }
        if (estimate(text) > inputTokens) {
            // Cut the unticked label groups, then fill them back in list order while they fit.
            List<Group> kept = new ArrayList<>(
                    groups.stream().filter(PromptBuilder::keptInGroupsPrompt).toList());
            for (Group group : groups) {
                if (keptInGroupsPrompt(group)) {
                    continue;
                }
                List<Group> candidate = new ArrayList<>(kept);
                candidate.add(group);
                List<Group> ordered = inListOrder(groups, candidate);
                if (estimate(renderGroups(context, redaction, ordered, folders, properties, false)) > inputTokens) {
                    break;
                }
                kept = candidate;
            }
            groups = inListOrder(groups, kept);
            text = renderGroups(context, redaction, groups, folders, properties, labels);
        }
        if (estimate(text) > inputTokens) {
            properties.removeIf(property -> property.owner().kind() != PropertyOwner.Kind.TYPE);
            text = renderGroups(context, redaction, groups, folders, properties, labels);
        }
        if (estimate(text) > inputTokens) {
            String minimal = renderGroups(context, redaction, groups, List.of(), List.of(), false);
            if (estimate(minimal) > inputTokens) {
                return new Prompt(minimal, true, true, redaction);
            }
            List<LocationItem> kept = new ArrayList<>();
            for (LocationItem folder : folders) {
                kept.add(folder);
                if (estimate(renderGroups(context, redaction, groups, kept, properties, false)) > inputTokens) {
                    kept.removeLast();
                    break;
                }
            }
            folders = kept;
            text = renderGroups(context, redaction, groups, folders, properties, false);
            if (estimate(text) > inputTokens) {
                text = renderGroups(context, redaction, groups, folders, List.of(), false);
            }
        }
        return new Prompt(text, trimmed, false, redaction);
    }

    /**
     * Groups that the groups prompt never cuts: ticked groups, type groups (a type source or a repository
     * type), location groups, and groups without sources.
     */
    private static boolean keptInGroupsPrompt(Group group) {
        return group.ticked()
                || group.repositoryType() != null
                || group.sources().isEmpty()
                || group.sources().stream()
                        .anyMatch(source ->
                                source instanceof Source.TypeSource || source instanceof Source.LocationSource);
    }

    private static List<Group> inListOrder(List<Group> all, List<Group> chosen) {
        return all.stream().filter(chosen::contains).toList();
    }

    private String render(
            String template,
            AiContext context,
            Redaction redaction,
            List<LocationItem> folders,
            List<PropertyItem> properties,
            boolean labels,
            String message,
            List<ChatTurn> history) {
        String result = template.replace("{format}", format)
                .replace("{groups}", section("Ticked groups", groups(context.groups(), redaction)))
                .replace(
                        "{set}",
                        section(
                                "Groups of this run",
                                context.set().stream().map(redaction::group).toList()))
                .replace("{runMappingIds}", section("Cards of this run", context.runMappingIds()))
                .replace("{schema}", schema(context.schema(), context.counts(), redaction, folders, properties, labels))
                .replace("{mappings}", section("Current mappings", mappings(context.mappings(), redaction)))
                .replace("{flags}", section("Open flags", flags(context.flags())));
        if (message != null) {
            result = result.replace("{history}", history.isEmpty() ? "(none)" : history(history))
                    .replace("{message}", message);
        }
        return result;
    }

    private String renderGroups(
            AiGroupContext context,
            Redaction redaction,
            List<Group> groups,
            List<LocationItem> folders,
            List<PropertyItem> properties,
            boolean labels) {
        return groupsTemplate
                .replace("{groups}", section("Current groups", groups(groups, redaction)))
                .replace(
                        "{schema}", schema(context.schema(), context.counts(), redaction, folders, properties, labels));
    }

    private static String schema(
            RepositorySchema schema,
            AiContext.Counts counts,
            Redaction redaction,
            List<LocationItem> folders,
            List<PropertyItem> properties,
            boolean labels) {
        List<Map<String, Object>> types = schema.types().stream()
                .map(type -> map(
                        "qname", type.qname(),
                        "title", type.title(),
                        "parent", type.parent(),
                        "mandatoryAspects", type.mandatoryAspects()))
                .toList();
        List<Map<String, Object>> props = properties.stream()
                .map(property -> map(
                        "qname",
                        property.qname(),
                        "title",
                        property.title(),
                        "dataType",
                        property.dataType().name().toLowerCase(java.util.Locale.ROOT),
                        "owner",
                        property.owner().kind() == PropertyOwner.Kind.COMMON
                                ? "common"
                                : property.owner().qname()))
                .toList();
        StringBuilder text = new StringBuilder();
        text.append(section("Counts", counts)).append("\n\n");
        text.append(section("Repository types", types)).append("\n\n");
        text.append(section("Properties", props)).append("\n\n");
        if (labels) {
            Map<String, Object> labelMap = new LinkedHashMap<>();
            labelMap.put(
                    "tags",
                    schema.tags().stream().map(tag -> redaction.tag(tag.name())).toList());
            labelMap.put(
                    "categories",
                    schema.categories().stream()
                            .map(category -> redaction.category(category.path()))
                            .toList());
            text.append(section("Labels", labelMap)).append("\n\n");
        }
        text.append(section(
                "Folders",
                folders.stream().map(folder -> redaction.folder(folder.path())).toList()));
        return text.toString();
    }

    /** Each group as {name, sources, repositoryType}, with redacted names and sources. */
    private static List<Map<String, Object>> groups(List<Group> groups, Redaction redaction) {
        return groups.stream()
                .map(group -> {
                    Map<String, Object> item = map(
                            "name",
                            redaction.group(group.name()),
                            "sources",
                            group.sources().stream()
                                    .map(source -> source(source, redaction))
                                    .toList());
                    if (group.repositoryType() != null) {
                        item.put("repositoryType", group.repositoryType());
                    }
                    return item;
                })
                .toList();
    }

    private static List<Map<String, Object>> mappings(List<WorkingMapping> mappings, Redaction redaction) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < mappings.size(); i++) {
            WorkingMapping mapping = mappings.get(i);
            List<Map<String, Object>> rows = new ArrayList<>();
            for (PropertyRow row : mapping.userRows()) {
                rows.add(map(
                        "sourceProperty", row.sourceProperty(),
                        "targetProperty", row.targetProperty(),
                        "dataType", row.dataType().name().toLowerCase(java.util.Locale.ROOT)));
            }
            result.add(map(
                    "position", i,
                    "id", mapping.id(),
                    "targetContentType", redaction.group(mapping.targetContentType()),
                    "source", source(mapping.source(), redaction),
                    "properties", rows));
        }
        return result;
    }

    private static Map<String, Object> source(Source source, Redaction redaction) {
        return switch (source) {
            case Source.LocationSource location ->
                map("type", "folder", "path", redaction.folder(location.path()), "includeSubfolders", true);
            case Source.TypeSource type -> map("type", "contentType", "contentType", type.contentType());
            case Source.TagSource tag -> map("type", "tag", "tag", redaction.tag(tag.tag()));
            case Source.CategorySource category -> map("type", "category", "path", redaction.category(category.path()));
            case Source.PropertySource property ->
                map("type", "property", "property", property.property(), "value", property.value());
        };
    }

    /** Each flag with the id of its mapping and the message the user sees (the text key when there is none). */
    private static List<Map<String, Object>> flags(List<AiContext.FlagInfo> flags) {
        return flags.stream()
                .map(flag -> map(
                        "mappingId",
                        flag.mappingId(),
                        "message",
                        flag.text() == null || flag.text().isBlank() ? flag.textKey() : flag.text()))
                .toList();
    }

    private static String history(List<ChatTurn> history) {
        StringBuilder text = new StringBuilder();
        for (ChatTurn turn : history) {
            text.append(turn.role().equals("assistant") ? "Assistant: " : "User: ")
                    .append(turn.text())
                    .append('\n');
        }
        return text.toString().trim();
    }

    private static String section(String heading, Object value) {
        return heading + ":\n" + MAPPER.writeValueAsString(value);
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static String resource(String name) {
        try (InputStream input = PromptBuilder.class.getClassLoader().getResourceAsStream(name)) {
            if (input == null) {
                throw new IllegalStateException("Missing resource " + name);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
