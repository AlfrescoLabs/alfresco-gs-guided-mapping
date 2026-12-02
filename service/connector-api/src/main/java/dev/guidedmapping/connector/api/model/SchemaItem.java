package dev.guidedmapping.connector.api.model;

/** A schema element that a direct lookup can return. */
public sealed interface SchemaItem permits LocationItem, TagItem, CategoryItem, PropertyItem {}
