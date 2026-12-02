package dev.guidedmapping.app.api;

import dev.guidedmapping.app.config.GmProperties;
import dev.guidedmapping.app.connectors.ConnectorRegistry;
import dev.guidedmapping.app.net.HostGuard;
import dev.guidedmapping.app.net.HttpClient5RepositoryHttp;
import dev.guidedmapping.app.session.ConnectionState;
import dev.guidedmapping.app.session.IdentityNormaliser;
import dev.guidedmapping.app.session.SessionState;
import dev.guidedmapping.connector.api.Connector;
import dev.guidedmapping.connector.api.ConnectorSession;
import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.RepositoryException;
import dev.guidedmapping.connector.api.model.ConnectionInfo;
import dev.guidedmapping.connector.api.model.ConnectionSettings;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Adds, lists and removes repository connections of the session. */
@RestController
public class ConnectionsController {

    private final ConnectorRegistry connectors;
    private final HostGuard hostGuard;
    private final GmProperties properties;

    public ConnectionsController(ConnectorRegistry connectors, HostGuard hostGuard, GmProperties properties) {
        this.connectors = connectors;
        this.hostGuard = hostGuard;
        this.properties = properties;
    }

    @GetMapping("/api/connections")
    public List<Dtos.ConnectionResponse> list(HttpServletRequest request) {
        return SessionState.of(request.getSession(true)).all().stream()
                .map(state -> response(state, List.of()))
                .toList();
    }

    @PostMapping("/api/connections")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.ConnectionResponse add(@Valid @RequestBody Dtos.AddConnectionRequest body, HttpServletRequest request) {
        URI baseUrl = IdentityNormaliser.normaliseBaseUrl(body.baseUrl());
        boolean insecure = baseUrl.getScheme().equals("http");
        if (insecure && !body.allowInsecureHttp()) {
            throw new RepositoryException(ErrorCode.INSECURE_HTTP_NOT_CONFIRMED, "http:// without confirmation");
        }
        Connector connector = connectors.get(body.connector());
        char[] password = body.password().toCharArray();
        GmProperties.Repository repository = properties.repository();
        HttpClient5RepositoryHttp http = new HttpClient5RepositoryHttp(
                baseUrl,
                body.username(),
                password,
                hostGuard,
                repository.maxConcurrent(),
                repository.connectTimeout(),
                repository.retries(),
                repository.backoff());
        ConnectionSettings settings = settings(baseUrl, body.username(), password, http);
        ConnectionInfo info;
        try {
            info = connector.testConnection(settings);
        } catch (RuntimeException e) {
            http.close();
            Arrays.fill(password, '\0');
            throw e;
        }
        String identity = IdentityNormaliser.identity(connector.id(), baseUrl, body.username());
        ConnectionState state = new ConnectionState(
                UUID.randomUUID().toString(), body.name(), identity, connector, settings, http, info);
        SessionState.of(request.getSession(true)).add(state);

        List<String> warnings = new ArrayList<>();
        if (IdentityNormaliser.isLoopbackHost(baseUrl)) {
            warnings.add("loopback-host");
        }
        if (insecure) {
            warnings.add("insecure-http");
        }
        return response(state, warnings);
    }

    @DeleteMapping("/api/connections/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String id, HttpServletRequest request) {
        SessionState sessions = SessionState.of(request.getSession(true));
        sessions.get(id);
        sessions.remove(id);
    }

    private ConnectionSettings settings(URI baseUrl, String username, char[] password, HttpClient5RepositoryHttp http) {
        GmProperties.Schema schema = properties.schema();
        GmProperties.Repository repository = properties.repository();
        return new ConnectionSettings(
                baseUrl,
                username,
                password,
                http,
                new SchemaLimits(
                        schema.maxFolders(),
                        schema.maxFolderDepth(),
                        schema.maxTags(),
                        schema.maxCategoryNodes(),
                        schema.maxCategoryDepth(),
                        schema.pageSize()),
                properties.alfresco().excludedNamespaces(),
                properties.alfresco().locationRoots(),
                repository.timeout(),
                repository.facetBatchTimeout(),
                repository.facetBatchSize(),
                properties.check().sampleExtraTries(),
                properties.check().sampleOffsetLimit(),
                new ConnectorSession());
    }

    private static Dtos.ConnectionResponse response(ConnectionState state, List<String> warnings) {
        ConnectionInfo info = state.info();
        return new Dtos.ConnectionResponse(
                state.id(),
                state.identity(),
                state.name(),
                info.product(),
                info.version(),
                info.host(),
                info.readAs(),
                warnings);
    }
}
