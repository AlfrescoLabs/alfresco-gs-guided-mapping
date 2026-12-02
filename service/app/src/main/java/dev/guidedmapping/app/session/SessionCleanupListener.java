package dev.guidedmapping.app.session;

import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.stereotype.Component;

/** Closes the connections of a session when it ends, so clients close and passwords are cleared. */
@Component
public class SessionCleanupListener implements HttpSessionListener {

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        Object state = event.getSession().getAttribute(SessionState.ATTRIBUTE);
        if (state instanceof SessionState sessionState) {
            sessionState.closeAll();
        }
    }

    /** Used by "Disconnect". */
    public static void close(ConnectionState state) {
        state.close();
    }
}
