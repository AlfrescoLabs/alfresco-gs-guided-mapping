package dev.guidedmapping.core.ai;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/** One change the AI asks for. The browser applies the operations in list order. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "op")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Operation.AddOp.class, name = "add"),
    @JsonSubTypes.Type(value = Operation.UpdateOp.class, name = "update"),
    @JsonSubTypes.Type(value = Operation.DeleteOp.class, name = "delete"),
    @JsonSubTypes.Type(value = Operation.MoveOp.class, name = "move")
})
public sealed interface Operation {

    record AddOp(AiMapping mapping) implements Operation {}

    record UpdateOp(String id, AiMapping mapping) implements Operation {}

    record DeleteOp(String id) implements Operation {}

    /** {@code toIndex} is 0-based and refers to the list after the earlier operations. */
    record MoveOp(String id, int toIndex) implements Operation {}
}
