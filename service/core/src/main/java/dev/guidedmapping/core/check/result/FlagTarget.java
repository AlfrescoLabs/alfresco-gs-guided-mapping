package dev.guidedmapping.core.check.result;

/** Which reference a flag is about: a source, a property, or the mapping id. */
public record FlagTarget(String kind, String value) {

    public static FlagTarget source(String value) {
        return new FlagTarget("source", value);
    }

    public static FlagTarget property(String value) {
        return new FlagTarget("property", value);
    }

    public static FlagTarget id(String value) {
        return new FlagTarget("id", value);
    }
}
