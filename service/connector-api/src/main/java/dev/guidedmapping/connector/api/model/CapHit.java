package dev.guidedmapping.connector.api.model;

/** A cap that cut the schema read. {@code level} is null for caps without levels (tags). */
public record CapHit(Cap cap, int limit, Integer level) {

    public enum Cap {
        FOLDERS,
        TAGS,
        CATEGORIES
    }
}
