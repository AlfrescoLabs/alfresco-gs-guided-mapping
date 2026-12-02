package dev.guidedmapping.core.check.result;

import java.util.Map;

/** A matched sample item: name, display path and the values of the mapped properties. */
public record PreviewItem(String name, String path, Map<String, String> values) {

    public PreviewItem {
        values = Map.copyOf(values);
    }
}
