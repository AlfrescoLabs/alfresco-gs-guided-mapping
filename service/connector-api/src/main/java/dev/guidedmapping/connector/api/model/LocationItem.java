package dev.guidedmapping.connector.api.model;

/** A folder. {@code path} is the stored form, for example {@code /Sites/legal/documentLibrary/Contracts}. */
public record LocationItem(String nodeId, String path, String display, int depth) implements SchemaItem {}
