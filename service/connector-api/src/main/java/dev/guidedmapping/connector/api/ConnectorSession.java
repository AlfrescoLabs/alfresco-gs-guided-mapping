package dev.guidedmapping.connector.api;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

/**
 * State that a connector keeps for one connection, such as which API method works on this server
 * and caches. The application creates one per connection; the connector owns its content.
 */
public final class ConnectorSession {

    private final ConcurrentMap<String, Object> values = new ConcurrentHashMap<>();

    public <T> Optional<T> get(String key, Class<T> type) {
        return Optional.ofNullable(values.get(key)).map(type::cast);
    }

    public void put(String key, Object value) {
        values.put(key, value);
    }

    @SuppressWarnings("unchecked")
    public <T> T computeIfAbsent(String key, Function<String, T> loader) {
        return (T) values.computeIfAbsent(key, loader);
    }
}
