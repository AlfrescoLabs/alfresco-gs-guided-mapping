package dev.guidedmapping.app;

import dev.guidedmapping.core.testing.FakeConnector;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Registers the test connector with id {@code fake}. */
@TestConfiguration
public class FakeConnectorConfig {

    @Bean
    FakeConnector fakeConnector() {
        return new FakeConnector();
    }
}
