package dev.guidedmapping.core.check.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.guidedmapping.core.model.FlagSubject;
import java.util.List;
import java.util.Map;

/** One flag on a mapping. {@code acceptable} flags can be accepted; {@code accepted} says if they are. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Flag(
        String code,
        String variant,
        FlagSubject subject,
        FlagTarget target,
        String textKey,
        Map<String, String> params,
        List<String> actions,
        boolean acceptable,
        boolean accepted) {

    public Flag {
        params = Map.copyOf(params);
        actions = List.copyOf(actions);
    }

    public Flag withAccepted(boolean value) {
        return new Flag(code, variant, subject, target, textKey, params, actions, acceptable, value);
    }

    public boolean open() {
        return !accepted;
    }
}
