package dev.guidedmapping.app.api;

import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.SchemaValidator;
import dev.guidedmapping.core.suggest.RuleSuggester;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Rule-based suggestions for the groups of one suggestion run, from the stored schema of a connection. */
@RestController
public class SuggestController {

    private final RuleSuggester suggester;
    private final SchemaValidator validator;

    public SuggestController(RuleSuggester suggester, SchemaValidator validator) {
        this.suggester = suggester;
        this.validator = validator;
    }

    @PostMapping("/api/connections/{id}/suggestions")
    public Dtos.SuggestionsResponse suggestions(
            @PathVariable String id, @Valid @RequestBody Dtos.SuggestionsRequest body, HttpServletRequest request) {
        List<Group> set = GroupJson.read(body.set(), validator);
        ConnectionState state = SessionState.of(request.getSession(true)).get(id);
        return new Dtos.SuggestionsResponse(
                suggester.suggest(state.schema(), set, state.connector().createdDateProperty()));
    }
}
