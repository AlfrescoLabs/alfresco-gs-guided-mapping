package dev.guidedmapping.app.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.guidedmapping.connector.api.model.CapHit;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.SchemaItem;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import dev.guidedmapping.core.ai.AiReason;
import dev.guidedmapping.core.ai.Operation;
import dev.guidedmapping.core.model.Group;
import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.model.WorkingMapping;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** REST request and response bodies. */
public final class Dtos {

    private Dtos() {}

    public record ConfigResponse(
            List<NamingRow> namingTable, List<ConnectorInfo> connectors, AiStatus ai, SchemaLimits limits) {}

    public record NamingRow(String signal, String hint, Map<String, String> values) {}

    public record ConnectorInfo(String id, String namingColumn) {}

    public record AiStatus(boolean available, String reason, String provider, String model) {}

    public record AddConnectionRequest(
            @NotBlank @Size(min = 1, max = 60) String name,
            @NotBlank String connector,
            @NotBlank String baseUrl,
            @NotBlank String username,
            @NotNull String password,
            boolean allowInsecureHttp) {

        @Override
        public String toString() {
            return "AddConnectionRequest[name=" + name + ", connector=" + connector + ", baseUrl=" + baseUrl
                    + ", username=" + username + "]";
        }
    }

    public record ConnectionResponse(
            String id,
            String identity,
            String name,
            String product,
            String version,
            String host,
            String readAs,
            List<String> warnings) {}

    public record SchemaResponse(RepositorySchema schema, Counts counts, List<CapHit> caps) {}

    public record Counts(int locations, int types, int properties, int labels) {}

    public record LookupRequest(
            @NotBlank String kind, @NotBlank String value) {}

    public record LookupResponse(boolean found, SchemaItem item, boolean outsideSchema) {}

    /** The groups of one suggestion run; checked against the group schema before use. */
    public record SuggestionsRequest(@NotNull JsonNode set) {}

    public record SuggestionsResponse(List<WorkingMapping> mappings) {}

    public record GroupsResponse(List<Group> groups) {}

    /** All current groups; checked against the group schema before use. */
    public record AiGroupsRequest(
            @NotBlank String connectionId, @NotNull JsonNode groups) {}

    public record AiGroupDropped(String name, String textKey) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AiGroupsResponse(
            boolean available, AiReason reason, List<Group> groups, List<AiGroupDropped> dropped, boolean trimmed) {

        static AiGroupsResponse unavailable(AiReason reason) {
            return new AiGroupsResponse(false, reason, List.of(), List.of(), false);
        }
    }

    public record CheckRequest(
            @NotBlank String connectionId,
            int revision,
            @NotBlank String mode,
            String baselineSampleId,
            List<Source> earlierSources,
            @NotNull JsonNode state) {}

    public record SampleRequest(@NotBlank String connectionId) {}

    public record SampleResponse(String sampleId, int sampleSize, long total, String method) {}

    public record ExportRequest(
            @NotBlank String connectionId,
            int revision,
            String baselineSampleId,
            List<Source> earlierSources,
            @NotNull JsonNode state) {}

    public record BlockedFlag(int index, String mappingId, String code) {}

    public record AiFlag(String mappingId, String code, String textKey, Map<String, String> params, String text) {}

    public record AiTurn(String role, String text) {}

    /** {@code mappingRevs} is keyed by the browser-only local key; the server ignores it. */
    public record AiRequest(
            @NotBlank String connectionId,
            int revision,
            @NotNull JsonNode state,
            Map<String, Integer> mappingRevs,
            List<AiFlag> flags,
            String message,
            List<AiTurn> history,
            List<String> set,
            List<String> runMappingIds) {}

    public record AiInvalid(JsonNode operation, String textKey) {}

    public record AiNotSure(String mappingId, String signal) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AiResponse(
            boolean available,
            AiReason reason,
            String reply,
            List<Operation> operations,
            List<AiInvalid> invalid,
            List<AiNotSure> notSure) {

        static AiResponse unavailable(AiReason reason) {
            return new AiResponse(false, reason, null, List.of(), List.of(), List.of());
        }
    }
}
