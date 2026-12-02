package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.guidedmapping.connector.api.model.DataType;

/** One property row. Row 0 of every mapping is the generated content type row ({@code generated = true}). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PropertyRow(
        String sourceProperty, String targetProperty, DataType dataType, String format, Boolean generated) {

    public static final String CONTENT_TYPE = "contentType";

    public static PropertyRow of(String sourceProperty, String targetProperty, DataType dataType, String format) {
        return new PropertyRow(sourceProperty, targetProperty, dataType, format, null);
    }

    public boolean markedGenerated() {
        return Boolean.TRUE.equals(generated);
    }
}
