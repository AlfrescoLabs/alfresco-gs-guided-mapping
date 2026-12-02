package dev.guidedmapping.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.testing.FixtureSchemas;
import java.util.List;
import org.junit.jupiter.api.Test;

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
                .contains("Target content types:")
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
}
