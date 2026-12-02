package dev.guidedmapping.connector.alfresco;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SampleItem;
import dev.guidedmapping.connector.api.model.TagItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.random.RandomGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The shared sample: one document from each of {@code size} random DBID ranges, weighted by the
 * number of documents in its range. Falls back to random offsets when DBID ranges do not work.
 */
final class DbidSampler {

    static final String DBID_METHOD_KEY = "alfresco.dbidMethod";
    private static final String SORT = "sort";
    private static final String STATS = "stats";
    private static final String NONE = "none";
    private static final List<String> INCLUDE = List.of("properties", "path", "aspectNames");

    private final AlfrescoApi api;
    private final IndexCounter counter;
    private final ItemMapper mapper;

    DbidSampler(AlfrescoApi api, List<TagItem> schemaTags) {
        this.api = api;
        this.counter = new IndexCounter(api);
        this.mapper = new ItemMapper(api, schemaTags);
    }

    Sample sample(int size, RandomGenerator random) {
        long total = counter.total();
        if (total == 0) {
            return new Sample(UUID.randomUUID().toString(), 0, Sample.Method.DBID, List.of(), false);
        }
        OptionalLong maxDbid = maxDbid();
        if (maxDbid.isPresent()) {
            try {
                return byDbid(size, random, total, maxDbid.getAsLong());
            } catch (RangeNotSupported e) {
                // Fallback below.
            }
        }
        return byOffset(size, random, total);
    }

    private Sample byDbid(int size, RandomGenerator random, long total, long maxDbid) {
        long width = Math.max(1, maxDbid / total);
        long upper = Math.max(1, maxDbid - width + 1);
        Map<String, SampleItem> items = new LinkedHashMap<>();
        int extra = api.settings().sampleExtraTries();
        int attempts = 0;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            while (items.size() < size && attempts < size + extra) {
                int wanted = Math.min(size - items.size(), size + extra - attempts);
                List<Future<SampleItem>> futures = new ArrayList<>();
                for (int i = 0; i < wanted; i++) {
                    long start = 1 + random.nextLong(upper);
                    futures.add(pool.submit(() -> range(start, start + width - 1)));
                }
                attempts += wanted;
                for (Future<SampleItem> future : futures) {
                    SampleItem item = get(future);
                    if (item != null) {
                        items.putIfAbsent(item.nodeId(), item);
                    }
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return new Sample(UUID.randomUUID().toString(), total, Sample.Method.DBID, List.copyOf(items.values()), false);
    }

    private SampleItem range(long from, long to) {
        ObjectNode body = AlfrescoApi.query(DocumentFilter.and("sys:node-dbid:[" + from + " TO " + to + "]"), 1, 0);
        INCLUDE.forEach(body.putArray("include")::add);
        HttpResult result = api.searchRaw(body, api.settings().requestTimeout());
        if (result.status() == 400 || result.status() == 500) {
            throw new RangeNotSupported();
        }
        JsonNode list = AlfrescoApi.MAPPER.readTree(
                StatusMapper.requireSuccess(result, "sample range").body());
        JsonNode entries = AlfrescoApi.entries(list);
        if (entries.isEmpty()) {
            return null;
        }
        return mapper.map(entries.get(0).path("entry"), AlfrescoApi.totalItems(list));
    }

    private Sample byOffset(int size, RandomGenerator random, long total) {
        long limit = Math.min(total, api.settings().sampleOffsetLimit());
        Map<String, SampleItem> items = new LinkedHashMap<>();
        int extra = api.settings().sampleExtraTries();
        for (int attempt = 0; items.size() < Math.min(size, limit) && attempt < size + extra; attempt++) {
            ObjectNode body = AlfrescoApi.query(DocumentFilter.QUERY, 1, (int) random.nextLong(limit));
            INCLUDE.forEach(body.putArray("include")::add);
            JsonNode entries = AlfrescoApi.entries(api.search(body));
            if (!entries.isEmpty()) {
                SampleItem item = mapper.map(entries.get(0).path("entry"), 1);
                items.putIfAbsent(item.nodeId(), item);
            }
        }
        return new Sample(
                UUID.randomUUID().toString(), total, Sample.Method.OFFSET, List.copyOf(items.values()), false);
    }

    /** The highest DBID by the first working method: sort by DBID, then the stats max. */
    OptionalLong maxDbid() {
        String method =
                api.settings().session().get(DBID_METHOD_KEY, String.class).orElse(null);
        if (method == null || method.equals(SORT)) {
            OptionalLong value = bySort();
            if (value.isPresent()) {
                api.settings().session().put(DBID_METHOD_KEY, SORT);
                return value;
            }
        }
        if (method == null || method.equals(STATS)) {
            OptionalLong value = byStats();
            if (value.isPresent()) {
                api.settings().session().put(DBID_METHOD_KEY, STATS);
                return value;
            }
        }
        api.settings().session().put(DBID_METHOD_KEY, NONE);
        return OptionalLong.empty();
    }

    private OptionalLong bySort() {
        ObjectNode body = AlfrescoApi.query(DocumentFilter.QUERY, 1, 0);
        body.putArray("include").add("properties");
        body.putArray("sort")
                .addObject()
                .put("type", "FIELD")
                .put("field", "DBID")
                .put("ascending", false);
        HttpResult result = api.searchRaw(body, api.settings().requestTimeout());
        if (!result.isSuccess()) {
            return OptionalLong.empty();
        }
        JsonNode dbid = AlfrescoApi.entries(AlfrescoApi.MAPPER.readTree(result.body()))
                .path(0)
                .path("entry")
                .path("properties")
                .path("sys:node-dbid");
        return dbid.isNumber() ? OptionalLong.of(dbid.asLong()) : OptionalLong.empty();
    }

    private OptionalLong byStats() {
        ObjectNode body = AlfrescoApi.query(DocumentFilter.QUERY, 1, 0);
        body.putArray("stats").addObject().put("field", "DBID").put("label", "dbid");
        HttpResult result = api.searchRaw(body, api.settings().requestTimeout());
        if (!result.isSuccess()) {
            return OptionalLong.empty();
        }
        return maxFromStats(AlfrescoApi.MAPPER.readTree(result.body()));
    }

    /** Reads {@code context.facets[type=stats].buckets[].metrics[type=max].value.max}. */
    static OptionalLong maxFromStats(JsonNode response) {
        for (JsonNode facet : response.path("list").path("context").path("facets")) {
            if (!"stats".equals(facet.path("type").asText())) {
                continue;
            }
            for (JsonNode bucket : facet.path("buckets")) {
                for (JsonNode metric : bucket.path("metrics")) {
                    if ("max".equals(metric.path("type").asText())) {
                        JsonNode max = metric.path("value").path("max");
                        if (max.isNumber()) {
                            return OptionalLong.of((long) max.asDouble());
                        }
                    }
                }
            }
        }
        return OptionalLong.empty();
    }

    private static SampleItem get(Future<SampleItem> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RepositoryException(ErrorCode.TIMEOUT, "sample interrupted");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new RepositoryException(ErrorCode.REPOSITORY_ERROR, "sample failed", e.getCause());
        }
    }

    private static final class RangeNotSupported extends RuntimeException {}
}
