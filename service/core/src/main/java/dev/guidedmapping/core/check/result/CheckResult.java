package dev.guidedmapping.core.check.result;

import dev.guidedmapping.core.model.FlagSubject;
import java.util.List;

/**
 * The result of one check. The sample fields are null in review mode. {@code offsetLimit} is the limit of the
 * offset sampling method (for the note {@code note.offsetLimit}), and null when that method was not used.
 */
public record CheckResult(
        int revision,
        String sampleId,
        Integer sampleSize,
        Long total,
        String sampleMethod,
        int openFlags,
        List<ResetFlag> resetAcceptedFlags,
        List<String> notes,
        Integer offsetLimit,
        List<MappingCheck> mappings) {

    public CheckResult {
        resetAcceptedFlags = List.copyOf(resetAcceptedFlags);
        notes = List.copyOf(notes);
        mappings = List.copyOf(mappings);
    }

    /** An accepted flag that depends on the sample and needs a new decision after a new sample. */
    public record ResetFlag(int index, String mappingId, String code, FlagSubject subject) {}
}
