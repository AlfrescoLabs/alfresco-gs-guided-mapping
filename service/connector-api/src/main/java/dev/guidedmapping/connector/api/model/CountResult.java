package dev.guidedmapping.connector.api.model;

import dev.guidedmapping.connector.api.ErrorCode;

/** An exact index count, or the reason why it is not available. */
public sealed interface CountResult permits CountResult.Exact, CountResult.Unavailable {

    record Exact(long count) implements CountResult {}

    record Unavailable(ErrorCode code) implements CountResult {}
}
