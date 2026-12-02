package dev.guidedmapping.core.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A flag the user accepted. The shape of {@code subject} depends on {@code code}. */
public record AcceptedFlag(String code, FlagSubject subject, String acceptedAt) {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @JsonCreator
    static AcceptedFlag fromJson(
            @JsonProperty("code") String code,
            @JsonProperty("subject") JsonNode subject,
            @JsonProperty("acceptedAt") String acceptedAt) {
        Class<? extends FlagSubject> type = switch (code) {
            case "F1" -> FlagSubject.SourceSubject.class;
            case "F2", "F3" -> FlagSubject.PropertySubject.class;
            case "F6" -> FlagSubject.OverlapSubject.class;
            default -> throw new IllegalArgumentException("Flag " + code + " cannot be accepted");
        };
        return new AcceptedFlag(code, MAPPER.treeToValue(subject, type), acceptedAt);
    }
}
