package dev.guidedmapping.app.api;

import dev.guidedmapping.ai.AiAvailability;
import dev.guidedmapping.app.config.GmProperties;
import dev.guidedmapping.app.connectors.ConnectorRegistry;
import dev.guidedmapping.connector.api.model.SchemaLimits;
import dev.guidedmapping.core.targets.NamingTable;
import dev.guidedmapping.core.targets.TargetTypes;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/config}. It also starts a session, which sets the CSRF cookie. */
@RestController
public class ConfigController {

    private final TargetTypes targets;
    private final NamingTable namingTable;
    private final ConnectorRegistry connectors;
    private final GmProperties properties;
    private final AiAvailability ai;

    public ConfigController(
            TargetTypes targets,
            NamingTable namingTable,
            ConnectorRegistry connectors,
            GmProperties properties,
            AiAvailability ai) {
        this.targets = targets;
        this.namingTable = namingTable;
        this.connectors = connectors;
        this.properties = properties;
        this.ai = ai;
    }

    @GetMapping("/api/config")
    public Dtos.ConfigResponse config(HttpServletRequest request) {
        request.getSession(true);
        GmProperties.Schema schema = properties.schema();
        return new Dtos.ConfigResponse(
                targets.all(),
                namingTable.rows().stream()
                        .map(row -> new Dtos.NamingRow(row.signal(), row.hint(), row.values()))
                        .toList(),
                connectors.all().stream()
                        .map(connector -> new Dtos.ConnectorInfo(connector.id(), connector.namingColumn()))
                        .toList(),
                new Dtos.AiStatus(
                        ai.available(), ai.reason() == null ? null : ai.reason().value(), ai.provider(), ai.model()),
                new SchemaLimits(
                        schema.maxFolders(),
                        schema.maxFolderDepth(),
                        schema.maxTags(),
                        schema.maxCategoryNodes(),
                        schema.maxCategoryDepth(),
                        schema.pageSize()));
    }
}
