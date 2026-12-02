package dev.guidedmapping.app.session;

import dev.guidedmapping.app.net.HttpClient5RepositoryHttp;
import dev.guidedmapping.connector.api.Connector;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.CountResult;
import dev.guidedmapping.connector.api.model.RepositorySchema;
import dev.guidedmapping.connector.api.model.Sample;
import dev.guidedmapping.connector.api.model.SchemaItem;
import dev.guidedmapping.core.check.CheckContext;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The server state of one connection within a session. All methods synchronise on the instance,
 * so concurrent requests see one state.
 */
public class ConnectionState implements CheckContext {

    private final String id;
    private final String name;
    private final String identity;
    private final Connector connector;
    private final ConnectionSettings settings;
    private final HttpClient5RepositoryHttp http;
    private final ConnectionInfo info;
    private final Set<String> earlierSourceKeys = new LinkedHashSet<>();
    private final Map<String, CountResult> countCache = new ConcurrentHashMap<>();
    private final Map<String, SchemaItem> lookupCache = new ConcurrentHashMap<>();
    private RepositorySchema schema;
    private Sample sample;
    private Instant lastSampleRequest;
    private boolean closed;

    public ConnectionState(
            String id,
            String name,
            String identity,
            Connector connector,
            ConnectionSettings settings,
            HttpClient5RepositoryHttp http,
            ConnectionInfo info) {
        this.id = id;
        this.name = name;
        this.identity = identity;
        this.connector = connector;
        this.settings = settings;
        this.http = http;
        this.info = info;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String identity() {
        return identity;
    }

    @Override
    public Connector connector() {
        return connector;
    }

    @Override
    public ConnectionSettings settings() {
        return settings;
    }

    @Override
    public ConnectionInfo info() {
        return info;
    }

    public synchronized RepositorySchema currentSchema() {
        return schema;
    }

    /** Stores a new schema read; the previous schema's source keys are added to the earlier keys. */
    public synchronized void replaceSchema(RepositorySchema newSchema, Set<String> previousSourceKeys) {
        earlierSourceKeys.addAll(previousSourceKeys);
        schema = newSchema;
        countCache.clear();
        lookupCache.clear();
    }

    public synchronized Set<String> earlierSourceKeysView() {
        return Set.copyOf(earlierSourceKeys);
    }

    public synchronized Sample currentSample() {
        return sample;
    }

    public synchronized void replaceSample(Sample newSample) {
        sample = newSample;
    }

    public synchronized Instant lastSampleRequest() {
        return lastSampleRequest;
    }

    public synchronized void markSampleRequest(Instant when) {
        lastSampleRequest = when;
    }

    public synchronized Map<String, CountResult> countCacheView() {
        return countCache;
    }

    public synchronized Map<String, SchemaItem> lookupCacheView() {
        return lookupCache;
    }

    @Override
    public synchronized RepositorySchema schema() {
        if (schema == null) {
            throw new RepositoryException(ErrorCode.NO_SCHEMA, "No schema read for connection " + id);
        }
        return schema;
    }

    @Override
    public synchronized Set<String> earlierSourceKeys() {
        return Set.copyOf(earlierSourceKeys);
    }

    @Override
    public synchronized Sample sampleOrTake(Supplier<Sample> taker) {
        if (sample == null) {
            sample = taker.get();
        }
        return sample;
    }

    @Override
    public Map<String, CountResult> countCache() {
        return countCache;
    }

    @Override
    public Map<String, SchemaItem> lookupCache() {
        return lookupCache;
    }

    /** Closes the HTTP client and clears the password. Safe to call more than once. */
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        http.close();
        Arrays.fill(settings.password(), '\0');
    }
}
