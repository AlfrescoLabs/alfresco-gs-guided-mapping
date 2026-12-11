package dev.guidedmapping.connector.api.model;

import java.util.List;

/**
 * A repository type. {@code document} is true when items of the type are documents (for Alfresco, a type
 * below {@code cm:content}), false for folder types and other types.
 */
public record TypeItem(
        String qname,
        String title,
        String parent,
        List<String> mandatoryAspects,
        List<String> properties,
        boolean document) {

    public TypeItem {
        mandatoryAspects = List.copyOf(mandatoryAspects);
        properties = List.copyOf(properties);
    }
}
