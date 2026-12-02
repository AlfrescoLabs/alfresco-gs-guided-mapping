package dev.guidedmapping.app.session;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The connections of one HTTP session, by connection id. Stored as a session attribute. */
public class SessionState {

    public static final String ATTRIBUTE = "gm.sessionState";

    private final Map<String, ConnectionState> connections = new LinkedHashMap<>();

    public static SessionState of(HttpSession session) {
        synchronized (session) {
            Object value = session.getAttribute(ATTRIBUTE);
            if (value instanceof SessionState state) {
                return state;
            }
            SessionState state = new SessionState();
            session.setAttribute(ATTRIBUTE, state);
            return state;
        }
    }

    public synchronized List<ConnectionState> all() {
        return new ArrayList<>(connections.values());
    }

    public synchronized ConnectionState get(String id) {
        ConnectionState state = connections.get(id);
        if (state == null) {
            throw new RepositoryException(ErrorCode.UNKNOWN_CONNECTION, "Unknown connection " + id);
        }
        return state;
    }

    /** Adds a connection; an existing connection with the same identity is closed and replaced. */
    public synchronized void add(ConnectionState state) {
        Optional<ConnectionState> existing = connections.values().stream()
                .filter(other -> other.identity().equals(state.identity()))
                .findFirst();
        existing.ifPresent(other -> {
            connections.remove(other.id());
            other.close();
        });
        connections.put(state.id(), state);
    }

    public synchronized void remove(String id) {
        ConnectionState state = connections.remove(id);
        if (state != null) {
            SessionCleanupListener.close(state);
        }
    }

    synchronized void closeAll() {
        connections.values().forEach(ConnectionState::close);
        connections.clear();
    }
}
