package dev.guidedmapping.connector.api.model;

/**
 * A mapping source without connector details. For the property kind, {@code property} is the QName
 * and {@code value} the typed value. {@code nodeId}, {@code dataType} and {@code tokenised} are
 * helpers and not part of {@link #key()}.
 */
public record NeutralSource(
        Kind kind, String value, String property, String nodeId, DataType dataType, String tokenised) {

    public enum Kind {
        LOCATION,
        TYPE,
        TAG,
        CATEGORY,
        PROPERTY
    }

    public String key() {
        return kind.name().toLowerCase(java.util.Locale.ROOT) + "|" + value + "|" + (property == null ? "" : property);
    }
}
