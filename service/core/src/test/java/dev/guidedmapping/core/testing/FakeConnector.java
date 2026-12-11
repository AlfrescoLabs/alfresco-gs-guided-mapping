package dev.guidedmapping.core.testing;

import dev.guidedmapping.connector.api.Connector;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.CategoryItem;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.LookupKind;
import dev.guidedmapping.connector.api.model.NeutralSource;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SchemaItem;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;

/** A connector for tests. Every answer can be set, and calls are counted per method. */
public class FakeConnector implements Connector {

    public static final String PASSWORD = "secret-password";

    private final String id;
    private final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    private RepositorySchema schema = FixtureSchemas.seed();
    private Sample sample = FixtureSchemas.seedSample();
    private final Map<String, SchemaItem> lookups = new HashMap<>();
    private final Map<String, CountResult> counts = new HashMap<>();
    private final Map<String, List<CategoryItem>> subtrees = new HashMap<>();
    private ConnectionInfo info =
            new ConnectionInfo("Alfresco Content Services", "7.4.2", "alfresco.acme.com", "admin");

    public FakeConnector() {
        this("fake");
    }

    public FakeConnector(String id) {
        this.id = id;
    }

    private void count(String method) {
        calls.computeIfAbsent(method, key -> new AtomicInteger()).incrementAndGet();
    }

    public int calls(String method) {
        AtomicInteger value = calls.get(method);
        return value == null ? 0 : value.get();
    }

    public FakeConnector schema(RepositorySchema value) {
        schema = value;
        return this;
    }

    public FakeConnector sample(Sample value) {
        sample = value;
        return this;
    }

    public FakeConnector lookup(LookupKind kind, String value, SchemaItem item) {
        lookups.put(kind + "|" + value, item);
        return this;
    }

    public FakeConnector count(String key, CountResult result) {
        counts.put(key, result);
        return this;
    }

    public FakeConnector subtree(String categoryId, List<CategoryItem> items) {
        subtrees.put(categoryId, items);
        return this;
    }

    public FakeConnector info(ConnectionInfo value) {
        info = value;
        return this;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String namingColumn() {
        return "alfresco";
    }

    @Override
    public String createdDateProperty() {
        return "cm:created";
    }

    @Override
    public List<String> defaultCategoryRoots() {
        return List.of("Regions", "Languages", "Software Document Classification");
    }

    @Override
    public ConnectionInfo testConnection(ConnectionSettings settings) {
        count("testConnection");
        if (!PASSWORD.equals(new String(settings.password()))) {
            throw new RepositoryException(ErrorCode.SIGN_IN_FAILED, "fake: wrong password");
        }
        return info;
    }

    @Override
    public RepositorySchema readSchema(ConnectionSettings settings) {
        count("readSchema");
        return schema;
    }

    @Override
    public Optional<SchemaItem> lookup(ConnectionSettings settings, LookupKind kind, String value) {
        count("lookup");
        return Optional.ofNullable(lookups.get(kind + "|" + value));
    }

    @Override
    public Map<String, CountResult> countExact(ConnectionSettings settings, List<NeutralSource> sources) {
        count("countExact");
        Map<String, CountResult> result = new LinkedHashMap<>();
        for (NeutralSource source : sources) {
            result.put(source.key(), counts.getOrDefault(source.key(), new CountResult.Exact(0)));
        }
        return result;
    }

    @Override
    public Sample sample(ConnectionSettings settings, int size, RandomGenerator random) {
        count("sample");
        return sample;
    }

    @Override
    public List<CategoryItem> categorySubtree(ConnectionSettings settings, String categoryId) {
        count("categorySubtree");
        return subtrees.getOrDefault(categoryId, List.of());
    }
}
