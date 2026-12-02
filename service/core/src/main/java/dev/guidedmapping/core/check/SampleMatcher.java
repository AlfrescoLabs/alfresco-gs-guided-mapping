package dev.guidedmapping.core.check;

import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.core.model.Source;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/** Decides whether a sampled item matches a source. Locations use the primary path only. */
public final class SampleMatcher {

    private static final DateTimeFormatter ALFRESCO_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");

    private final SchemaIndex index;

    public SampleMatcher(SchemaIndex index) {
        this.index = index;
    }

    /**
     * A predicate for one source. {@code categoryIds} is the category and its descendants;
     * {@code dataType} is the data type of a property-equals property.
     */
    public Predicate<SampleItem> predicate(Source source, Set<String> categoryIds, DataType dataType) {
        return switch (source) {
            // The primary path of a document includes its own name, so a prefix match covers subfolders.
            case Source.LocationSource location -> item -> item.primaryPath().startsWith(location.path() + "/");
            case Source.TypeSource type -> item -> index.isSameOrSubtype(item.type(), type.contentType());
            case Source.TagSource tag ->
                item -> item.tags().stream().anyMatch(name -> name.equalsIgnoreCase(tag.tag()));
            case Source.CategorySource category ->
                item -> item.categoryIds().stream().anyMatch(categoryIds::contains);
            case Source.PropertySource equals ->
                item -> valueEquals(item.properties().get(equals.property()), equals.value(), dataType);
        };
    }

    static boolean valueEquals(Object actual, String expected, DataType type) {
        if (actual == null) {
            return false;
        }
        if (actual instanceof Collection<?> values) {
            return values.stream().anyMatch(value -> valueEquals(value, expected, type));
        }
        String text = actual.toString().trim();
        String wanted = expected.trim();
        DataType effective = type == null ? DataType.STRING : type;
        try {
            return switch (effective) {
                case STRING -> text.toLowerCase(Locale.ROOT).equals(wanted.toLowerCase(Locale.ROOT));
                case INTEGER, DECIMAL -> new BigDecimal(text).compareTo(new BigDecimal(wanted)) == 0;
                case BOOLEAN -> text.equalsIgnoreCase(wanted);
                case DATE ->
                    utcDate(text).equals(LocalDate.parse(wanted.length() >= 10 ? wanted.substring(0, 10) : wanted));
                case DATETIME -> instant(text).equals(instant(wanted));
            };
        } catch (DateTimeParseException | NumberFormatException e) {
            return false;
        }
    }

    private static LocalDate utcDate(String text) {
        if (text.length() == 10) {
            return LocalDate.parse(text);
        }
        return instant(text).atOffset(ZoneOffset.UTC).toLocalDate();
    }

    private static Instant instant(String text) {
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException e) {
            return OffsetDateTime.parse(text, ALFRESCO_DATETIME).toInstant();
        }
    }

    /** True when the item has a non-empty value for the property. */
    public static boolean hasValue(SampleItem item, String property) {
        Object value = item.properties().get(property);
        if (value == null) {
            return false;
        }
        if (value instanceof Collection<?> values) {
            return !values.isEmpty();
        }
        return !value.toString().isBlank();
    }
}
