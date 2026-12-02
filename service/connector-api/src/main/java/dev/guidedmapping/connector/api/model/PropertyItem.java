package dev.guidedmapping.connector.api.model;

/** A property. {@code tokenised} is {@code true}, {@code false} or {@code both}, as in the content model. */
public record PropertyItem(
        String qname, String title, DataType dataType, String repositoryType, PropertyOwner owner, String tokenised)
        implements SchemaItem {

    public boolean exactlyCountable() {
        return dataType != DataType.STRING || "false".equals(tokenised) || "both".equals(tokenised);
    }
}
