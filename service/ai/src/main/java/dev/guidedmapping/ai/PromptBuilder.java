package dev.guidedmapping.ai;

import dev.guidedmapping.connector.api.model.LocationItem;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.connector.api.model.PropertyOwner;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.targets.TargetType;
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
 * Builds the prompt within the input budget. Target types, repository types and the current mappings
 * are always sent. When the prompt is too large, the schema is trimmed in this order: folders deeper than 2
 * levels, then labels, then properties not owned by a type; then folders at depth 1 and 2 are kept in schema
 * order until the budget is full. Chat history keeps the most recent turns that fit.
 */
public final class PromptBuilder {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final int inputTokens;
    private final String format;
    private final String suggestTemplate;
    private final String chatTemplate;

    public PromptBuilder(int inputTokens) {
        this(inputTokens, resource("prompts/format.txt"), resource("prompts/suggest.st"), resource("prompts/chat.st"));
    }

    PromptBuilder(int inputTokens, String format, String suggestTemplate, String chatTemplate) {
        this.inputTokens = inputTokens;
        this.format = format;
        this.suggestTemplate = suggestTemplate;
        this.chatTemplate = chatTemplate;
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
        Redaction redaction = Redaction.of(context.schema(), context.redactNames());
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
                .replace("{targets}", section("Target content types", targets(context.targets())))
                .replace("{schema}", schema(context, redaction, folders, properties, labels))
                .replace("{mappings}", section("Current mappings", mappings(context.mappings(), redaction)))
                .replace("{flags}", section("Open flags", flags(context.flags())));
        if (message != null) {
            result = result.replace("{history}", history.isEmpty() ? "(none)" : history(history))
                    .replace("{message}", message);
        }
        return result;
    }

    private static String schema(
            AiContext context,
            Redaction redaction,
            List<LocationItem> folders,
            List<PropertyItem> properties,
            boolean labels) {
        RepositorySchema schema = context.schema();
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
        text.append(section("Counts", context.counts())).append("\n\n");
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

    private static List<Map<String, Object>> targets(List<TargetType> targets) {
        return targets.stream()
                .map(target -> map(
                        "name",
                        target.name(),
                        "synonyms",
                        target.synonyms(),
                        "properties",
                        target.properties().stream()
                                .map(property -> map(
                                        "name",
                                        property.name(),
                                        "title",
                                        property.title(),
                                        "dataType",
                                        property.dataType().name().toLowerCase(java.util.Locale.ROOT)))
                                .toList()))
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
                    "targetContentType", mapping.targetContentType(),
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
