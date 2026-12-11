package dev.guidedmapping.app.api;

import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.core.groups.RuleGroups;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /api/connections/{id}/groups}: the groups the rules propose from the stored schema. */
@RestController
public class GroupsController {

    private final RuleGroups ruleGroups;

    public GroupsController(RuleGroups ruleGroups) {
        this.ruleGroups = ruleGroups;
    }

    @PostMapping("/api/connections/{id}/groups")
    public Dtos.GroupsResponse groups(@PathVariable String id, HttpServletRequest request) {
        ConnectionState state = SessionState.of(request.getSession(true)).get(id);
        return new Dtos.GroupsResponse(
                ruleGroups.build(state.schema(), state.connector().defaultCategoryRoots()));
    }
}
