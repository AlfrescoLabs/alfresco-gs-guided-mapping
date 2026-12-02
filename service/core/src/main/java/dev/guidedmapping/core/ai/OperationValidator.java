package dev.guidedmapping.core.ai;

import dev.guidedmapping.core.check.CheckContext;
import dev.guidedmapping.core.check.ReferenceChecker;
import dev.guidedmapping.core.check.SchemaIndex;
import dev.guidedmapping.core.model.PropertyRow;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.suggest.NameNormaliser;
import dev.guidedmapping.core.targets.TargetType;
import dev.guidedmapping.core.targets.TargetTypes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Checks AI operations with the same rules as every other edit: the {@code aiMapping} schema, then the
 * reference check against the schema read (no connector lookups) and the target types. Invalid operations
 * are dropped and listed; checkable doubts are reported as "not sure" signals.
 */
public final class OperationValidator {

    public static final String INVALID_SCHEMA = "ai.invalid.schema";
    public static final String INVALID_REFERENCE = "ai.invalid.reference";
    public static final String INVALID_UNKNOWN_ID = "ai.invalid.unknownId";

    private final SchemaValidator schemaValidator;
    private final TargetTypes targets;
    private final JsonMapper mapper;

    public OperationValidator(SchemaValidator schemaValidator, TargetTypes targets, JsonMapper mapper) {
        this.schemaValidator = schemaValidator;
        this.targets = targets;
        this.mapper = mapper;
    }

    public record Invalid(JsonNode operation, String textKey) {}

    public record NotSure(String mappingId, String signal) {}

    public record Result(List<Operation> operations, List<Invalid> invalid, List<NotSure> notSure) {}

    /**
     * @param raw the operations as the model wrote them
     * @param context the connection; only its schema and lookup cache are used
     * @param current the mappings of the request, for {@code update}, {@code delete} and {@code move} ids
     * @param trimmed true when the prompt did not hold the whole schema
     */
    public Result validate(List<JsonNode> raw, CheckContext context, List<WorkingMapping> current, boolean trimmed) {
        SchemaIndex index = new SchemaIndex(context.schema());
        ReferenceChecker checker = new ReferenceChecker(context, index, false);
        Set<String> ids = new HashSet<>();
        current.forEach(mapping -> ids.add(mapping.id()));
        List<Operation> operations = new ArrayList<>();
        List<Invalid> invalid = new ArrayList<>();
        List<NotSure> notSure = new ArrayList<>();
        for (JsonNode node : raw) {
            String problem = problem(node, checker, ids);
            if (problem != null) {
                invalid.add(new Invalid(node, problem));
                continue;
            }
            Operation operation = mapper.treeToValue(node, Operation.class);
            operations.add(operation);
            switch (operation) {
                case Operation.AddOp add -> {
                    ids.add(add.mapping().id());
                    if (nameOnly(add.mapping(), index)) {
                        notSure.add(new NotSure(add.mapping().id(), "name-only"));
                    }
                }
                case Operation.DeleteOp delete -> ids.remove(delete.id());
                default -> {}
            }
        }
        if (!invalid.isEmpty()) {
            notSure.add(new NotSure(null, "dropped-references"));
        }
        if (trimmed) {
            notSure.add(new NotSure(null, "trimmed-schema"));
        }
        return new Result(List.copyOf(operations), List.copyOf(invalid), List.copyOf(notSure));
    }

    /** The text key of the first problem of one operation, or null when it is valid. */
    private String problem(JsonNode node, ReferenceChecker checker, Set<String> ids) {
        String op = node.path("op").asString("");
        switch (op) {
            case "add", "update" -> {
                if (op.equals("update") && !ids.contains(node.path("id").asString(""))) {
                    return INVALID_UNKNOWN_ID;
                }
                JsonNode mapping = node.path("mapping");
                addSignal(mapping);
                if (!mapping.isObject()
                        || !schemaValidator.validateAiMapping(mapping).isEmpty()) {
                    return INVALID_SCHEMA;
                }
                AiMapping parsed;
                try {
                    parsed = mapper.treeToValue(mapping, AiMapping.class);
                } catch (RuntimeException e) {
                    return INVALID_SCHEMA;
                }
                return references(parsed, checker) ? null : INVALID_REFERENCE;
            }
            case "delete" -> {
                return ids.contains(node.path("id").asString("")) ? null : INVALID_UNKNOWN_ID;
            }
            case "move" -> {
                if (!node.path("toIndex").isInt() || node.path("toIndex").asInt() < 0) {
                    return INVALID_SCHEMA;
                }
                return ids.contains(node.path("id").asString("")) ? null : INVALID_UNKNOWN_ID;
            }
            default -> {
                return INVALID_SCHEMA;
            }
        }
    }

    /** The neutral {@code signal} follows from the native {@code type}; the model may leave it out. */
    private static void addSignal(JsonNode mapping) {
        if (mapping.path("source") instanceof ObjectNode source && !source.has("signal")) {
            String signal = switch (source.path("type").asString("")) {
                case "folder" -> "location";
                case "contentType" -> "type";
                case "tag", "category" -> "label";
                case "property" -> "property";
                default -> null;
            };
            if (signal != null) {
                source.put("signal", signal);
            }
        }
    }

    private boolean references(AiMapping mapping, ReferenceChecker checker) {
        if (targets.byName(mapping.targetContentType()).isEmpty()) {
            return false;
        }
        if (!checker.source(mapping.source()).found()) {
            return false;
        }
        for (PropertyRow row : mapping.properties()) {
            if (row.markedGenerated() || checker.property(row.sourceProperty()).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** An added mapping that rests only on its source name being the target name or a synonym. */
    private boolean nameOnly(AiMapping mapping, SchemaIndex index) {
        if (!mapping.properties().isEmpty()) {
            return false;
        }
        String name = NameNormaliser.normalise(sourceName(mapping.source(), index));
        return !name.isEmpty()
                && targets.byName(mapping.targetContentType())
                        .map((TargetType target) -> target.matchesName(name))
                        .orElse(false);
    }

    private static String sourceName(Source source, SchemaIndex index) {
        return switch (source) {
            case Source.LocationSource location -> lastSegment(location.path());
            case Source.TypeSource type ->
                index.type(type.contentType()).map(item -> item.title()).orElse(type.contentType());
            case Source.TagSource tag -> tag.tag();
            case Source.CategorySource category -> lastSegment(category.path());
            case Source.PropertySource property -> "";
        };
    }

    private static String lastSegment(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }
}
