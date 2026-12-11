package dev.guidedmapping.core.model;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * Validates JSON against the shipped schemas. The schema {@code $id} URLs are mapped to the
 * classpath, so cross-file references resolve without network access.
 */
public final class SchemaValidator {

    public static final String ID_PREFIX = "https://guidedmapping.dev/schema/";
    private static final String MAPPING = ID_PREFIX + "mapping.schema.json";
    private static final String WORKING = ID_PREFIX + "working-state.schema.json";

    private final Schema exportSchema;
    private final Schema workingSchema;
    private final Schema aiMappingSchema;
    private final Schema aiGroupSchema;
    private final Schema groupsSchema;

    public SchemaValidator() {
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemaIdResolvers(resolvers -> resolvers.mapPrefix(ID_PREFIX, "classpath:schema/")));
        exportSchema = registry.getSchema(SchemaLocation.of(MAPPING));
        workingSchema = registry.getSchema(SchemaLocation.of(WORKING));
        aiMappingSchema = registry.getSchema(SchemaLocation.of(MAPPING + "#/$defs/aiMapping"));
        aiGroupSchema = registry.getSchema(SchemaLocation.of(MAPPING + "#/$defs/aiGroup"));
        groupsSchema = registry.getSchema(SchemaLocation.of(MAPPING + "#/$defs/groups"));
    }

    public List<ValidationError> validateExport(JsonNode node) {
        return convert(exportSchema.validate(node));
    }

    public List<ValidationError> validateWorking(JsonNode node) {
        return convert(workingSchema.validate(node));
    }

    public List<ValidationError> validateAiMapping(JsonNode node) {
        return convert(aiMappingSchema.validate(node));
    }

    /** One group proposed by the AI, after its names were restored. */
    public List<ValidationError> validateAiGroup(JsonNode node) {
        return convert(aiGroupSchema.validate(node));
    }

    /** A list of groups, as sent by the browser in a request body. */
    public List<ValidationError> validateGroups(JsonNode node) {
        return convert(groupsSchema.validate(node));
    }

    private static List<ValidationError> convert(List<Error> errors) {
        return errors.stream()
                .map(error -> new ValidationError(error.getInstanceLocation().toString(), error.getMessage()))
                .toList();
    }

    /** One schema error. {@code pointer} is the JSON location of the failing value. */
    public record ValidationError(String pointer, String message) {}
}
