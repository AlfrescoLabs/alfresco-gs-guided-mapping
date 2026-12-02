package dev.guidedmapping.app.config;

import dev.guidedmapping.connector.alfresco.AlfrescoConnector;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The connectors of the application. The connector modules themselves do not depend on Spring. */
@Configuration
public class ConnectorConfig {

    @Bean
    AlfrescoConnector alfrescoConnector() {
        return new AlfrescoConnector();
    }
}
