package dev.guidedmapping.connector.api.model;

/** Who declares a property: a type, an aspect, or the common list. {@code qname} is null for common. */
public record PropertyOwner(Kind kind, String qname) {

    public enum Kind {
        TYPE,
        ASPECT,
        COMMON
    }

    public static PropertyOwner common() {
        return new PropertyOwner(Kind.COMMON, null);
    }
}
