package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.DataType;
import dev.guidedmapping.connector.api.model.NeutralSource;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Exact index counts with facet queries, in batches. Property-equals facets go in their own
 * batches, so a server that rejects them only costs those sources their count.
 */
final class IndexCounter {

    static final String COUNT_ONLY_KEY = "alfresco.countOnlyMaxItems";

    private final AlfrescoApi api;

    IndexCounter(AlfrescoApi api) {
        this.api = api;
    }

    Map<String, CountResult> count(List<NeutralSource> sources) {
        Map<String, CountResult> result = new LinkedHashMap<>();
        Map<String, String> standard = new LinkedHashMap<>();
        Map<String, String> property = new LinkedHashMap<>();
        for (NeutralSource source : sources) {
            String query = query(source);
            if (query == null) {
                continue;
            }
            (source.kind() == NeutralSource.Kind.PROPERTY ? property : standard).put(source.key(), query);
        }
        result.putAll(batches(standard));
        result.putAll(batches(property));
        return result;
    }

    /** The facet query of a source, or null when it cannot be counted exactly. */
    static String query(NeutralSource source) {
        return switch (source.kind()) {
            case LOCATION ->
                source.nodeId() == null ? null : "ANCESTOR:\"workspace://SpacesStore/" + source.nodeId() + "\"";
            case TYPE -> "TYPE:" + Afts.quote(source.value());
            case TAG -> "TAG:" + Afts.quote(source.value());
            case CATEGORY -> Afts.categoryMembers(source.value());
            case PROPERTY ->
                exactlyCountable(source) ? "=" + source.property() + ":" + Afts.quote(literal(source)) : null;
        };
    }

    private static boolean exactlyCountable(NeutralSource source) {
        return source.dataType() != null && source.dataType() != DataType.STRING
                || "false".equals(source.tokenised())
                || "both".equals(source.tokenised());
    }

    private static String literal(NeutralSource source) {
        if (source.dataType() == DataType.DECIMAL || source.dataType() == DataType.INTEGER) {
            try {
                return new BigDecimal(source.value().trim()).toPlainString();
            } catch (NumberFormatException e) {
                return source.value();
            }
        }
        return source.value();
    }

    private Map<String, CountResult> batches(Map<String, String> queries) {
        Map<String, CountResult> result = new LinkedHashMap<>();
        List<Map.Entry<String, String>> all = new ArrayList<>(queries.entrySet());
        int size = Math.max(1, api.settings().facetBatchSize());
        for (int start = 0; start < all.size(); start += size) {
            List<Map.Entry<String, String>> batch = all.subList(start, Math.min(all.size(), start + size));
            try {
                result.putAll(batch(batch));
            } catch (RepositoryException e) {
                ErrorCode code = e.code() == ErrorCode.TIMEOUT ? ErrorCode.TIMEOUT : ErrorCode.UNREACHABLE;
                batch.forEach(entry -> result.put(entry.getKey(), new CountResult.Unavailable(code)));
            }
        }
        return result;
    }

    private Map<String, CountResult> batch(List<Map.Entry<String, String>> batch) {
        ObjectNode body = AlfrescoApi.query(DocumentFilter.QUERY, countOnlyMaxItems(), 0);
        ArrayNode facets = body.putArray("facetQueries");
        batch.forEach(entry -> facets.addObject().put("query", entry.getValue()).put("label", entry.getKey()));
        HttpResult response = api.searchRaw(body, api.settings().facetBatchTimeout());
        if (!response.isSuccess()) {
            throw new RepositoryException(ErrorCode.UNREACHABLE, "facet batch returned " + response.status());
        }
        JsonNode context =
                AlfrescoApi.MAPPER.readTree(response.body()).path("list").path("context");
        Map<String, Long> counts = new LinkedHashMap<>();
        context.path("facetQueries")
                .forEach(facet -> counts.put(
                        facet.path("label").asText(), facet.path("count").asLong()));
        for (JsonNode facet : context.path("facets")) {
            for (JsonNode bucket : facet.path("buckets")) {
                counts.putIfAbsent(
                        bucket.path("label").asText(), bucket.path("count").asLong());
            }
        }
        Map<String, CountResult> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : batch) {
            Long count = counts.get(entry.getKey());
            result.put(entry.getKey(), count == null ? new CountResult.Exact(0) : new CountResult.Exact(count));
        }
        return result;
    }

    /** 0 when the server accepts count-only searches, else 1 (checked once and cached per connection). */
    int countOnlyMaxItems() {
        return api.settings().session().computeIfAbsent(COUNT_ONLY_KEY, key -> {
            HttpResult probe = api.searchRaw(
                    AlfrescoApi.query(DocumentFilter.QUERY, 0, 0),
                    api.settings().requestTimeout());
            boolean works = probe.isSuccess()
                    && AlfrescoApi.MAPPER
                            .readTree(probe.body())
                            .path("list")
                            .path("pagination")
                            .has("totalItems");
            return works ? 0 : 1;
        });
    }

    long total() {
        HttpResult result = api.searchRaw(
                AlfrescoApi.query(DocumentFilter.QUERY, countOnlyMaxItems(), 0),
                api.settings().requestTimeout());
        return AlfrescoApi.totalItems(AlfrescoApi.MAPPER.readTree(
                StatusMapper.requireSuccess(result, "total").body()));
    }
}
