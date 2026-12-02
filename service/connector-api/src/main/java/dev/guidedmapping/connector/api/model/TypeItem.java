package dev.guidedmapping.connector.api.model;

import java.util.List;

public record TypeItem(
        String qname, String title, String parent, List<String> mandatoryAspects, List<String> properties) {

    public TypeItem {
        mandatoryAspects = List.copyOf(mandatoryAspects);
        properties = List.copyOf(properties);
    }
}
