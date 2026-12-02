package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.model.ConnectionInfo;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Product, version, host and the signed-in user, from the Discovery API and {@code people/-me-}. */
final class DiscoveryReader {

    static final String PRODUCT = "Alfresco Content Services";

    private DiscoveryReader() {}

    static ConnectionInfo read(AlfrescoApi api) {
        JsonNode version = api.get(AlfrescoApi.DISCOVERY, Map.of())
                .path("entry")
                .path("repository")
                .path("version");
        String text =
                version.path("major").asText("?") + "." + version.path("minor").asText("?") + "."
                        + version.path("patch").asText("0");
        String user = api.get(AlfrescoApi.API + "/people/-me-", Map.of())
                .path("entry")
                .path("id")
                .asText();
        return new ConnectionInfo(PRODUCT, text, api.settings().baseUrl().getHost(), user);
    }
}
