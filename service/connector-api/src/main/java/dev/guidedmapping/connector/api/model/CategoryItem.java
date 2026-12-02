package dev.guidedmapping.connector.api.model;

/** A category. {@code path} is the names joined by {@code /}, for example {@code HR/Personnel}. */
public record CategoryItem(String id, String path, String parentId) implements SchemaItem {}
