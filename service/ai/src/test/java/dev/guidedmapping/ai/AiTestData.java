package dev.guidedmapping.ai;

import dev.guidedmapping.core.groups.RuleGroups;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.time.Duration;
import java.util.List;

final class AiTestData {

    private static final List<String> ROOTS = List.of("Regions", "Languages", "Software Document Classification");

    private AiTestData() {}

    /** All rule groups of the seed schema: Contract, Invoice, Staff, HR, signed, urgent; none ticked. */
    static List<Group> ruleGroups() {
        return new RuleGroups().build(FixtureSchemas.seed(), ROOTS);
    }

    /** The ticked groups of the main flow: Contract, Invoice, and HR renamed to "HR document". */
    static List<Group> tickedGroups() {
        return ruleGroups().stream()
                .filter(group -> List.of("Contract", "Invoice", "HR").contains(group.name()))
                .map(group -> group.name().equals("HR") ? group.withName("HR document") : group)
                .map(group -> new Group(
                        group.name(),
                        group.origin(),
                        true,
                        group.sources(),
                        group.repositoryType(),
                        group.reason(),
                        group.suggestionsDone()))
                .toList();
    }

    static List<String> setNames() {
        return tickedGroups().stream().map(Group::name).toList();
    }

    static AiContext context(boolean redact) {
        return context(redact, List.of());
    }

    static AiContext context(boolean redact, List<WorkingMapping> mappings) {
        return new AiContext(
                FixtureSchemas.seed(),
                new AiContext.Counts(5, 2, 15, 4),
                tickedGroups(),
                setNames(),
                List.of(),
                mappings,
                List.of(new AiContext.FlagInfo(
                        "m-1",
                        "F1",
                        "flag.F1.estimate",
                        java.util.Map.of(),
                        "The sample found no items for this source.")),
                redact);
    }

    static AiGroupContext groupContext(boolean redact, List<Group> groups) {
        return new AiGroupContext(FixtureSchemas.seed(), new AiContext.Counts(5, 2, 15, 4), groups, redact);
    }

    static AiSettings settings(String baseUrl, Duration timeout) {
        return new AiSettings(baseUrl, "ai/gpt-oss", "", 16384, 8000, 4000, timeout, false, "Docker Model Runner");
    }
}
