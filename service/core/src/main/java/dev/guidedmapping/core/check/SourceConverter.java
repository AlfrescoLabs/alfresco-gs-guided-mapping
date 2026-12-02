package dev.guidedmapping.core.check;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.PropertyItem;
import dev.guidedmapping.core.model.Source;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

/** Core sources to connector sources, with the helper fields the connector needs for counts. */
public final class SourceConverter {

    private SourceConverter() {}

    /** The key a source has in caches and in the earlier source lists. */
    public static String key(Source source) {
        return neutral(source, null, null).key();
    }

    public static NeutralSource neutral(Source source, String nodeId, PropertyItem property) {
        return switch (source) {
            case Source.LocationSource location ->
                new NeutralSource(NeutralSource.Kind.LOCATION, location.path(), null, nodeId, null, null);
            case Source.TypeSource type ->
                new NeutralSource(NeutralSource.Kind.TYPE, type.contentType(), null, null, null, null);
            case Source.TagSource tag -> new NeutralSource(NeutralSource.Kind.TAG, tag.tag(), null, null, null, null);
            case Source.CategorySource category ->
                new NeutralSource(NeutralSource.Kind.CATEGORY, category.path(), null, null, null, null);
            case Source.PropertySource equals ->
                new NeutralSource(
                        NeutralSource.Kind.PROPERTY,
                        property == null ? equals.value() : normaliseValue(equals.value(), property.dataType()),
                        equals.property(),
                        null,
                        property == null ? null : property.dataType(),
                        property == null ? null : property.tokenised());
        };
    }

    /** Typed values in the form the index expects: {@code yyyy-MM-dd}, ISO 8601, plain decimal. */
    static String normaliseValue(String value, DataType type) {
        String trimmed = value.trim();
        try {
            return switch (type) {
                case DATE ->
                    LocalDate.parse(trimmed.length() >= 10 ? trimmed.substring(0, 10) : trimmed)
                            .toString();
                case DATETIME -> OffsetDateTime.parse(trimmed).toString();
                case INTEGER, DECIMAL -> new BigDecimal(trimmed).toPlainString();
                case BOOLEAN -> Boolean.toString(Boolean.parseBoolean(trimmed));
                case STRING -> value;
            };
        } catch (DateTimeParseException | NumberFormatException e) {
            return value;
        }
    }
}
