package dev.guidedmapping.core.model;

/** The subject of an accepted flag. Records compare by value, so JSON key order does not matter. */
public sealed interface FlagSubject {

    /** F1: the mapping's source. */
    record SourceSubject(Source source) implements FlagSubject {}

    /** F2 and F3: the property id. */
    record PropertySubject(String property) implements FlagSubject {}

    /** F6: the other mapping, its source, and this mapping's position relative to it. */
    record OverlapSubject(String otherMapping, Source otherSource, Order order) implements FlagSubject {}

    enum Order {
        before,
        after
    }
}
