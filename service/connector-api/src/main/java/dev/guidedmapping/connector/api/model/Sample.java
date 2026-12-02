package dev.guidedmapping.connector.api.model;

import java.util.List;

public record Sample(String sampleId, long total, Method method, List<SampleItem> items, boolean approximateTotal) {

    public enum Method {
        DBID,
        OFFSET
    }

    public Sample {
        items = List.copyOf(items);
    }
}
