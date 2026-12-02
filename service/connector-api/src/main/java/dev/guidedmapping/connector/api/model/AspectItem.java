package dev.guidedmapping.connector.api.model;

import java.util.List;

public record AspectItem(String qname, String title, List<String> properties) {

    public AspectItem {
        properties = List.copyOf(properties);
    }
}
