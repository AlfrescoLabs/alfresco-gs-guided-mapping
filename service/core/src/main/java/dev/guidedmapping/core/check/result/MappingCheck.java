package dev.guidedmapping.core.check.result;

import java.util.List;
import java.util.Map;

/** The check result of one mapping. {@code index} is its position, so duplicate ids map to the right card. */
public record MappingCheck(
        int index,
        String id,
        String status,
        int openCount,
        String descriptionKey,
        Map<String, String> descriptionParams,
        CountView count,
        List<Flag> flags,
        List<PreviewItem> preview) {

    public MappingCheck {
        descriptionParams = Map.copyOf(descriptionParams);
        flags = List.copyOf(flags);
        preview = List.copyOf(preview);
    }
}
