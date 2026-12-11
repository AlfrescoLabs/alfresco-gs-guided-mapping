package dev.guidedmapping.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.TagItem;
import dev.guidedmapping.core.groups.RuleGroups;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.WorkingMapping;
import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PromptBuilderTest {

    @Test
    void tokenEstimate() {
        assertThat(PromptBuilder.estimate("")).isZero();
        assertThat(PromptBuilder.estimate("x".repeat(35))).isEqualTo(12);
    }

    @Test
    void fullPromptWhenItFits() {
        PromptBuilder.Prompt prompt = new PromptBuilder(8000).suggest(AiTestData.context(false));
        assertThat(prompt.trimmed()).isFalse();
        assertThat(prompt.text())
                .startsWith("TASK: SUGGEST")
                .contains("Ticked groups:")
                .contains("Groups of this run:\n[\"Contract\",\"Invoice\",\"HR document\"]")
                .contains("Cards of this run:\n[]")
                .doesNotContain("Target content types:")
                .contains(FixtureSchemas.CONTRACTS + "/2024/Q1")
                .contains("signed")
                .contains("cm:created")
                .contains("\"type\": \"folder\"")
                .contains("The sample found no items for this source.")
                .doesNotContain("flag.F1.estimate")
                .doesNotContain("{format}");
    }

    @Test
    void trimsDeepFoldersFirst() {
        int full = PromptBuilder.estimate(
                new PromptBuilder(100_000).suggest(AiTestData.context(false)).text());
        PromptBuilder.Prompt prompt = new PromptBuilder(full - 1).suggest(AiTestData.context(false));
        assertThat(prompt.trimmed()).isTrue();
        assertThat(prompt.text()).doesNotContain("/2024/Q1").contains(FixtureSchemas.CONTRACTS + "/2024\"");
        assertThat(prompt.text()).contains("Labels:");
    }

    /** The largest budget whose prompt does not contain {@code text}. */
    private static PromptBuilder.Prompt firstWithout(String text) {
        int budget = PromptBuilder.estimate(
                new PromptBuilder(100_000).suggest(AiTestData.context(false)).text());
        for (; budget > 0; budget--) {
            PromptBuilder.Prompt prompt = new PromptBuilder(budget).suggest(AiTestData.context(false));
            if (!prompt.text().contains(text)) {
                return prompt;
            }
        }
        throw new AssertionError("never removed: " + text);
    }

    @Test
    void thenLabelsThenPropertiesNotOwnedByAType() {
        PromptBuilder.Prompt noLabels = firstWithout("Labels:");
        assertThat(noLabels.text())
                .doesNotContain("/2024/Q1")
                .contains("\"qname\":\"cm:created\"")
                .contains("\"qname\":\"acme:country\"");
        PromptBuilder.Prompt typeOwnedOnly = firstWithout("\"qname\":\"cm:created\"");
        assertThat(typeOwnedOnly.text())
                .doesNotContain("Labels:")
                .doesNotContain("\"qname\":\"acme:country\"")
                .contains("\"qname\":\"acme:vendor\"")
                .contains(FixtureSchemas.CONTRACTS + "\"");
        PromptBuilder.Prompt fewerFolders = firstWithout(FixtureSchemas.CONTRACTS + "/2024\"");
        assertThat(fewerFolders.tooLarge()).isFalse();
        assertThat(fewerFolders.text())
                .contains(FixtureSchemas.CONTRACTS + "\"")
                .contains("Current mappings:");
    }

    @Test
    void schemaTooLargeWhenTheFixedPartsDoNotFit() {
        PromptBuilder.Prompt prompt = new PromptBuilder(100).suggest(AiTestData.context(false));
        assertThat(prompt.tooLarge()).isTrue();
    }

    @Test
    void redactionReplacesDeepFoldersTagsAndCategories() {
        PromptBuilder.Prompt prompt = new PromptBuilder(8000).suggest(AiTestData.context(true));
        assertThat(prompt.text())
                .contains(FixtureSchemas.CONTRACTS + "/2024/L1")
                .doesNotContain("Q1")
                .doesNotContain("\"signed\"")
                .contains("\"T1\"")
                .doesNotContain("HR/Personnel")
                .contains("\"C2\"");
    }

    @Test
    void historyKeepsTheMostRecentTurnsThatFit() {
        List<ChatTurn> history = List.of(
                new ChatTurn("user", "old " + "a".repeat(4000)),
                new ChatTurn("assistant", "middle answer"),
                new ChatTurn("user", "latest question"));
        int base = PromptBuilder.estimate(new PromptBuilder(100_000)
                .chat(AiTestData.context(false), "Explain the flags.", List.of())
                .text());
        PromptBuilder.Prompt prompt =
                new PromptBuilder(base + 200).chat(AiTestData.context(false), "Explain the flags.", history);
        assertThat(prompt.text())
                .contains("User: latest question")
                .contains("Assistant: middle answer")
                .doesNotContain("old aaa")
                .contains("User message:\nExplain the flags.");
    }

    @Test
    void eachPromptStartsWithItsTaskMarker() {
        PromptBuilder builder = new PromptBuilder(100_000);
        assertThat(builder.chat(AiTestData.context(false), "Hi", List.of()).text())
                .startsWith("TASK: CHAT");
        PromptBuilder.Prompt groups = builder.groups(AiTestData.groupContext(false, AiTestData.ruleGroups()));
        assertThat(groups.text())
                .startsWith("TASK: GROUPS")
                .contains("Current groups:")
                .contains("\"name\":\"Staff\"")
                .contains("\"repositoryType\":\"acme:contract\"")
                .doesNotContain("{groups}")
                .doesNotContain("{schema}");
        assertThat(groups.trimmed()).isFalse();
    }

    @Test
    void groupsPromptWithManyTagsKeepsTickedTypeAndLocationGroups() {
        RepositorySchema seed = FixtureSchemas.seed();
        List<TagItem> tags = new ArrayList<>();
        for (int i = 1; i <= 1000; i++) {
            tags.add(new TagItem("t" + i, "label number " + i));
        }
        RepositorySchema schema = new RepositorySchema(
                seed.locations(),
                seed.types(),
                seed.aspects(),
                seed.properties(),
                tags,
                seed.categories(),
                List.of(),
                false);
        List<Group> groups = new RuleGroups().build(schema, List.of());
        PromptBuilder.Prompt prompt =
                new PromptBuilder(8000).groups(new AiGroupContext(schema, AiContext.Counts.of(schema), groups, false));
        assertThat(prompt.tooLarge()).isFalse();
        assertThat(prompt.trimmed()).isTrue();
        assertThat(PromptBuilder.estimate(prompt.text())).isLessThanOrEqualTo(8000);
        assertThat(prompt.text())
                .contains("\"name\":\"Contract\"")
                .contains("\"name\":\"Invoice\"")
                .contains("\"name\":\"Staff\"")
                .contains("\"name\":\"label number 1\"")
                .doesNotContain("\"name\":\"label number 1000\"");
    }

    @Test
    void redactedGroupNamesArePlaceholdersInAllPrompts() {
        Group signed = AiTestData.ruleGroups().stream()
                .filter(group -> group.name().equals("signed"))
                .findFirst()
                .orElseThrow();
        Group ticked = new Group(signed.name(), signed.origin(), true, signed.sources(), null, null, false);
        String source = "{'signal':'label','type':'tag','tag':'signed'}";
        WorkingMapping mapping = JsonMapper.builder()
                .build()
                .readValue(
                        ("{'id':'m-1','targetContentType':'signed','source':" + source + ",'properties':[{"
                                        + "'sourceProperty':'signed','targetProperty':'contentType','dataType':'string',"
                                        + "'generated':true}],'acceptedFlags':[],'status':'suggested',"
                                        + "'reasonKey':'reason.tag','rev':1}")
                                .replace('\'', '"'),
                        WorkingMapping.class);
        AiContext context = new AiContext(
                FixtureSchemas.seed(),
                new AiContext.Counts(5, 2, 15, 4),
                List.of(ticked),
                List.of("signed"),
                List.of(),
                List.of(mapping),
                List.of(),
                true);
        String suggest = new PromptBuilder(100_000).suggest(context).text();
        String chat = new PromptBuilder(100_000).chat(context, "Hi", List.of()).text();
        String groups = new PromptBuilder(100_000)
                .groups(AiTestData.groupContext(true, List.of(ticked)))
                .text();
        for (String text : List.of(suggest, chat, groups)) {
            assertThat(text).doesNotContain("signed").contains("\"T1\"");
        }
        assertThat(suggest).contains("Groups of this run:\n[\"T1\"]").contains("\"targetContentType\":\"T1\"");
    }
}
