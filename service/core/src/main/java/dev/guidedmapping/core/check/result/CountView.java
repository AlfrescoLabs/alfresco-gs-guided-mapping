package dev.guidedmapping.core.check.result;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The count of a mapping: an exact index count, or an estimate from the shared sample. When an
 * index count is not available, {@code unavailable} is true and the estimate is set.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CountView(Long index, Long estimate, Boolean unavailable, int sampleSize) {}
