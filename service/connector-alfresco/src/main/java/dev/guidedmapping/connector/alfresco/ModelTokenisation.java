package dev.guidedmapping.connector.alfresco;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Reads {@code index/tokenised} of custom model properties from the model files in
 * {@code Data Dictionary/Models}. Properties not found there count as tokenised.
 */
final class ModelTokenisation {

    static final String SESSION_KEY = "alfresco.tokenisation";
    private static final Pattern PROPERTY =
            Pattern.compile("<property\\s+name=\"([^\"]+)\"\\s*>(.*?)</property>", Pattern.DOTALL);
    private static final Pattern TOKENISED = Pattern.compile("<tokenised>\\s*(true|false|both)\\s*</tokenised>");

    private ModelTokenisation() {}

    @SuppressWarnings("unchecked")
    static Map<String, String> read(AlfrescoApi api) {
        return api.settings().session().computeIfAbsent(SESSION_KEY, key -> load(api));
    }

    private static Map<String, String> load(AlfrescoApi api) {
        Map<String, String> result = new HashMap<>();
        try {
            String models = api.get(AlfrescoApi.API + "/nodes/-root-", Map.of("relativePath", "Data Dictionary/Models"))
                    .path("entry")
                    .path("id")
                    .asText();
            for (JsonNode child :
                    AlfrescoApi.entries(api.page(AlfrescoApi.API + "/nodes/" + models + "/children", Map.of(), 0))) {
                var content = api.getRaw(
                        AlfrescoApi.API + "/nodes/"
                                + child.path("entry").path("id").asText() + "/content",
                        Map.of());
                if (content.isSuccess()) {
                    parse(new String(content.body(), StandardCharsets.UTF_8), result);
                }
            }
        } catch (RuntimeException e) {
            // Fallback: every text property counts as tokenised.
        }
        return result;
    }

    static void parse(String xml, Map<String, String> result) {
        Matcher property = PROPERTY.matcher(xml);
        while (property.find()) {
            Matcher tokenised = TOKENISED.matcher(property.group(2));
            if (tokenised.find()) {
                result.put(property.group(1), tokenised.group(1));
            }
        }
    }
}
