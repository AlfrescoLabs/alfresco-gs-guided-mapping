package dev.guidedmapping.core.check;

import dev.guidedmapping.core.check.result.Flag;
import dev.guidedmapping.core.check.result.FlagTarget;
import dev.guidedmapping.core.model.AcceptedFlag;
import dev.guidedmapping.core.model.FlagSubject;
import dev.guidedmapping.core.model.Source;
import java.util.List;
import java.util.Map;

/** Builds flags F0 to F7 with their text keys, parameters and actions. */
public final class FlagEngine {

    public static final String ACCEPT = "accept";
    public static final String ACCEPT_ANYWAY = "accept-anyway";
    public static final String REMOVE_PROPERTY = "remove-property";
    public static final String REMOVE_ROW = "remove-row";
    public static final String REMOVE_REFERENCE = "remove-reference";
    public static final String DELETE_MAPPING = "delete-mapping";
    public static final String NEW_ID = "new-id";

    private final double f3MinShare;
    private final int f3MinMatches;

    public FlagEngine(double f3MinShare, int f3MinMatches) {
        this.f3MinShare = f3MinShare;
        this.f3MinMatches = f3MinMatches;
    }

    public double f3MinShare() {
        return f3MinShare;
    }

    public int f3MinMatches() {
        return f3MinMatches;
    }

    public Flag notReviewed() {
        return new Flag("F0", null, null, null, "flag.F0", Map.of(), List.of(ACCEPT), false, false);
    }

    public Flag noItems(Source source, boolean indexCount) {
        String variant = indexCount ? "index" : "estimate";
        return new Flag(
                "F1",
                variant,
                new FlagSubject.SourceSubject(source),
                null,
                "flag.F1." + variant,
                Map.of(),
                List.of(ACCEPT_ANYWAY),
                true,
                false);
    }

    public Flag otherType(String property, String title, String owner, String target) {
        return new Flag(
                "F2",
                null,
                new FlagSubject.PropertySubject(property),
                FlagTarget.property(property),
                "flag.F2",
                Map.of("property", title, "owner", owner, "target", target),
                List.of(REMOVE_PROPERTY, ACCEPT_ANYWAY),
                true,
                false);
    }

    public Flag rarelySet(String property, String title, int percent) {
        return new Flag(
                "F3",
                null,
                new FlagSubject.PropertySubject(property),
                FlagTarget.property(property),
                "flag.F3",
                Map.of("property", title, "percent", Integer.toString(percent)),
                List.of(REMOVE_PROPERTY, ACCEPT_ANYWAY),
                true,
                false);
    }

    public Flag missingSource(String display) {
        return new Flag(
                "F4",
                null,
                null,
                FlagTarget.source(display),
                "flag.F4",
                Map.of("source", display),
                List.of(DELETE_MAPPING),
                false,
                false);
    }

    public Flag duplicateTarget(String targetProperty) {
        return new Flag(
                "F5",
                null,
                null,
                FlagTarget.property(targetProperty),
                "flag.F5",
                Map.of("targetProperty", targetProperty),
                List.of(REMOVE_ROW),
                false,
                false);
    }

    public Flag overlap(
            String otherId, Source otherSource, String otherTarget, int otherIndex, boolean before, boolean contained) {
        FlagSubject.Order order = before ? FlagSubject.Order.before : FlagSubject.Order.after;
        String variant = contained ? "contained" : "overlap";
        return new Flag(
                "F6",
                variant,
                new FlagSubject.OverlapSubject(otherId, otherSource, order),
                null,
                "flag.F6." + variant,
                Map.of("other", otherTarget, "otherIndex", Integer.toString(otherIndex)),
                List.of(ACCEPT_ANYWAY),
                true,
                false);
    }

    public Flag unknownReference(FlagTarget target, String reference) {
        return new Flag(
                "F7",
                "reference",
                null,
                target,
                "flag.F7.reference",
                Map.of("reference", reference),
                List.of(REMOVE_REFERENCE, DELETE_MAPPING),
                false,
                false);
    }

    public Flag duplicateId(String id) {
        return new Flag(
                "F7",
                "duplicate-id",
                null,
                FlagTarget.id(id),
                "flag.F7.duplicate-id",
                Map.of("id", id),
                List.of(NEW_ID, DELETE_MAPPING),
                false,
                false);
    }

    /** Marks a flag accepted when an accepted flag with the same code and subject exists. */
    public static Flag applyAccepted(Flag flag, List<AcceptedFlag> accepted) {
        if (!flag.acceptable()) {
            return flag;
        }
        boolean match = accepted.stream()
                .anyMatch(item ->
                        item.code().equals(flag.code()) && item.subject().equals(flag.subject()));
        return flag.withAccepted(match);
    }
}
