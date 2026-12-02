package dev.guidedmapping.app.api;

import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.core.suggest.RuleSuggester;
import dev.guidedmapping.core.targets.TargetTypes;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Rule-based suggestions for the stored schema of a connection. */
@RestController
public class SuggestController {

    private final RuleSuggester suggester;
    private final TargetTypes targets;

    public SuggestController(RuleSuggester suggester, TargetTypes targets) {
        this.suggester = suggester;
        this.targets = targets;
    }

    @PostMapping("/api/connections/{id}/suggestions")
    public Dtos.SuggestionsResponse suggestions(@PathVariable String id, HttpServletRequest request) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(id);
        return new Dtos.SuggestionsResponse(suggester.suggest(state.schema(), targets));
    }
}
